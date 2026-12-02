// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.export

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.Random

/**
 * Deterministic content of [length] bytes: 64 KiB blocks of seeded random bytes whose first 8
 * bytes carry the block number, so reordered or repeated blocks are detected. Nothing is held
 * in memory beyond one block, which lets tests use files larger than Int.MAX_VALUE.
 */
class Pattern(val seed: Long, val length: Long) {
    private val base = ByteArray(BLOCK).also { Random(seed).nextBytes(it) }

    fun open(): InputStream = object : InputStream() {
        private var position = 0L
        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff
        }
        override fun read(buffer: ByteArray, offset: Int, count: Int): Int {
            if (position >= length) return -1
            val n = fill(position, buffer, offset, minOf(count.toLong(), length - position).toInt())
            position += n
            return n
        }
    }

    /** Writes up to [count] pattern bytes at [position] into [buffer] (never crossing a block). */
    fun fill(position: Long, buffer: ByteArray, offset: Int, count: Int): Int {
        val block = position / BLOCK
        val inBlock = (position % BLOCK).toInt()
        val n = minOf(count, BLOCK - inBlock)
        System.arraycopy(base, inBlock, buffer, offset, n)
        for (i in inBlock until minOf(8, inBlock + n)) buffer[offset + i - inBlock] = (block ushr (8 * i)).toByte()
        return n
    }

    fun bytes(): ByteArray = open().readBytes()

    companion object { const val BLOCK = 64 * 1024 }
}

/** In-memory engine storage: path to content. [lengthOverride] simulates a file changing size. */
class FakeSource(private val files: Map<String, Pattern>) : ExportSource {
    val lengthOverride = HashMap<String, Long>()
    var failOpen = false
    override fun resolve(savePath: String, relativePath: String) = "$savePath/$relativePath"
    override fun length(path: String) = lengthOverride[path] ?: files[path]?.length ?: -1
    override fun open(path: String): InputStream {
        if (failOpen) throw IOException("source gone")
        return files.getValue(path).open()
    }
}

/**
 * An in-memory document provider shaped like ExternalStorageProvider: case-insensitive names,
 * " (n)" auto-rename on create collisions, SecurityException after revocation and IOException
 * when the volume is gone. Files above [memoryLimit] bytes are compared with [largeContent]
 * while written and only their length is kept.
 */
class FakeTree(
    var supportsRename: Boolean = true,
    private val memoryLimit: Int = 8 * 1024 * 1024,
    private val largeContent: Pattern? = null,
) : ExportDestination {
    inner class Node(val id: String, var name: String, val isDirectory: Boolean, var parent: Node?) {
        val children = mutableListOf<Node>()
        var bytes = ByteArray(0)
        var largeLength = -1L
        var largeIntact = true
        val ref get() = DocRef(id, name, isDirectory, canRename = supportsRename)
    }

    var status = DestinationStatus.OK
    var available: Long? = null
    /** Called with the total bytes written so far, before each write. May throw or change [status]. */
    var onWrite: ((Long) -> Unit)? = null
    /** Flip the first byte written to matching file names, to fail read-back verification. */
    var corrupt: (String) -> Boolean = { false }
    val deleted = mutableListOf<String>()
    private var written = 0L
    private var nextId = 0
    private val nodes = HashMap<String, Node>()
    val root = node("root", isDirectory = true, parent = null)

    private fun node(name: String, isDirectory: Boolean, parent: Node?) =
        Node("doc${nextId++}", name, isDirectory, parent).also { nodes[it.id] = it; parent?.children?.add(it) }

    private fun check() {
        when (status) {
            DestinationStatus.OK -> Unit
            DestinationStatus.PERMISSION_REVOKED -> throw SecurityException("Permission Denial")
            DestinationStatus.UNAVAILABLE -> throw FileNotFoundException("volume missing")
        }
    }

    private fun lookup(ref: DocRef): Node { check(); return nodes[ref.id] ?: throw FileNotFoundException(ref.id) }
    private fun Node.has(name: String) = children.any { it.name.lowercase(Locale.ROOT) == name.lowercase(Locale.ROOT) }
    private fun Node.freeName(name: String): String {
        if (!has(name)) return name
        val dot = name.lastIndexOf('.')
        val (base, ext) = if (dot > 0) name.substring(0, dot) to name.substring(dot) else name to ""
        return generateSequence(1) { it + 1 }.map { "$base ($it)$ext" }.first { !has(it) }
    }

    override fun status() = status
    override fun root(): DocRef { check(); return root.ref }
    override fun children(directory: DocRef) = lookup(directory).children.map { it.ref }
    override fun createDirectory(parent: DocRef, name: String) = lookup(parent).let { node(it.freeName(name), true, it).ref }
    override fun createFile(parent: DocRef, name: String) = lookup(parent).let { node(it.freeName(name), false, it).ref }

    override fun openOutput(file: DocRef): OutputStream {
        val target = lookup(file)
        val damage = corrupt(target.name)
        return object : OutputStream() {
            private val memory = ByteArrayOutputStream()
            private var length = 0L
            private var intact = true
            private val expected = ByteArray(Pattern.BLOCK)
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
            override fun write(buffer: ByteArray, offset: Int, count: Int) {
                onWrite?.invoke(written)
                check()
                val data = buffer.copyOfRange(offset, offset + count)
                if (damage && length == 0L && count > 0) data[0] = (data[0] + 1).toByte()
                if (length + count <= memoryLimit) memory.write(data) else compareLarge(data)
                length += count
                written += count
            }
            private fun compareLarge(data: ByteArray) {
                val pattern = requireNotNull(largeContent) { "large write without expected content" }
                if (memory.size() > 0) { val head = memory.toByteArray(); memory.reset(); compareAt(pattern, 0, head) }
                compareAt(pattern, length, data)
            }
            private fun compareAt(pattern: Pattern, start: Long, data: ByteArray) {
                var done = 0
                while (done < data.size) {
                    val n = pattern.fill(start + done, expected, 0, data.size - done)
                    if (!java.util.Arrays.equals(expected, 0, n, data, done, done + n)) intact = false
                    done += n
                }
            }
            override fun close() {
                if (length > memoryLimit) { target.largeLength = length; target.largeIntact = intact }
                else { target.bytes = memory.toByteArray(); target.largeLength = -1 }
            }
        }
    }

    override fun openInput(file: DocRef): InputStream {
        val node = lookup(file)
        if (node.largeLength < 0) return ByteArrayInputStream(node.bytes)
        val pattern = Pattern(requireNotNull(largeContent).seed, node.largeLength)
        return if (node.largeIntact) pattern.open() else ByteArrayInputStream(ByteArray(0))
    }

    override fun delete(document: DocRef): Boolean {
        val node = lookup(document)
        node.parent?.children?.remove(node)
        nodes.remove(node.id)
        deleted += node.name
        return true
    }

    override fun rename(document: DocRef, name: String): DocRef? {
        if (!supportsRename) return null
        val node = lookup(document)
        node.name = node.parent!!.freeName(name)
        return node.ref
    }

    override fun availableBytes() = available

    // Test helpers.
    fun mkdir(path: String): Node = path.split('/').fold(root) { dir, name ->
        dir.children.firstOrNull { it.name == name } ?: node(name, true, dir)
    }
    fun put(path: String, content: ByteArray): Node {
        val parent = if ('/' in path) mkdir(path.substringBeforeLast('/')) else root
        return node(path.substringAfterLast('/'), false, parent).also { it.bytes = content }
    }
    fun find(path: String): Node? = path.split('/').fold(root as Node?) { dir, name -> dir?.children?.firstOrNull { it.name == name } }
    /** Every file as "path" sorted, for layout assertions. */
    fun listing(): List<String> {
        fun walk(node: Node, prefix: String): List<String> = node.children.flatMap {
            val path = if (prefix.isEmpty()) it.name else "$prefix/${it.name}"
            if (it.isDirectory) walk(it, path) + "$path/" else listOf(path)
        }
        return walk(root, "").sorted()
    }
}
