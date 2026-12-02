// SPDX-License-Identifier: GPL-3.0-or-later
// Loads one probe library the way System.loadLibrary does (the library is the root of its
// load group) and runs it. Usage: qbt_exception_probe <library.so> <writable dir>
#include <dlfcn.h>
#include <stdio.h>

int main(int argc, char **argv)
{
    if (argc != 3)
    {
        fprintf(stderr, "usage: %s <library.so> <writable dir>\n", argv[0]);
        return 64;
    }
    void *library = dlopen(argv[1], RTLD_NOW);
    if (!library)
    {
        fprintf(stderr, "dlopen: %s\n", dlerror());
        return 65;
    }
    int (*run)(void *, void *) = (int (*)(void *, void *))dlsym(library, "JNI_OnLoad");
    if (!run)
    {
        fprintf(stderr, "dlsym: %s\n", dlerror());
        return 66;
    }
    const int failures = run(NULL, argv[2]);
    printf("{\"library\":\"%s\",\"failures\":%d}\n", argv[1], failures);
    fflush(stdout);
    return failures == 0 ? 0 : 1;
}
