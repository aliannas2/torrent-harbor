# Development sessions and coordinator handoff

Workflow: [AGENT-WORKFLOW.md](AGENT-WORKFLOW.md). Its lanes run in parallel, each in its own worktree. The coordinator reviews and merges. Git and the per-package handoff files under `docs/handoffs/` are the channel between chats. Earlier single-worker prompts are in [archive/AGENT-KICKOFF-HISTORY.md](archive/AGENT-KICKOFF-HISTORY.md).

For tooling blockers, follow [Autonomous tool installation](../AGENTS.md#autonomous-tool-installation).

Every prompt below assumes the session opens at `/Users/emumba/projects/personal/qbittorrent-android` (the main checkout) and creates its own worktree. Origin is `aliannas2/torrent-harbor`. Push with the `aliannas2` account token as earlier handoffs did.

## Open prompts (updated 2026-12-07: R1 release built; soak running)

Main `43d11d5` has everything through Q3. The emulator MVP verdict is **GO** on the MVP candidate APK (`9b621bdb…`, from `4e5cd9e`); the phone check (PH3) is the last MVP gate. Each prompt checks the lease and branch state itself. Host rules: one emulator at a time; only the PH session touches the phone; never run `./gradlew --stop` (idle daemons exit after 10 minutes).

| Order | Session | Paste |
| --- | --- | --- |
| 1 | Codex PH chat | "Collect the PH3 soak" after 19:11 on 2026-12-07 |
| 2 | Codex PH chat, after the soak | [PH4: release smoke on the phone](#ph4-release-smoke-on-the-phone) |
| 3 | W1 chat | [W1 revised: product site on torrentharbor.annasali.cloud](#w1-product-site-on-torrentharborannasalicloud) |
| – | Q, F, U, N chats | nothing; idle |

### PH4: release smoke on the phone

```text
Lane Q (phone), assignment PH4, after the PH3 soak is collected. Same phone rules as PH1–PH3. Branch work/ph4-phone from origin/main. Install R1's release APK (docs/handoffs/2026-12-07-R1.md: /Users/emumba/projects/personal/torrent-harbor-native/build/r1/Torrent-Harbor-1.0.0-mvp.apk, SHA-256 829e0b88…; verify the hash and signing certificate d62d50e0…) with `adb -s <serial> install`, next to the debug app; do not uninstall the debug app. Run R1's PH4 smoke list: launch, engine Running with specialUse, one search, add and complete a small legal torrent, export it, force-stop and relaunch to confirm the transfer is restored. Release-only checks: the app is not debuggable (`run-as` must fail), and the Log shows no credentials. Handoff docs/handoffs/<date>-PH4.md with a go/no-go for daily use; ACCEPTANCE-LOG section; push and verify.
```

### W1: product site on torrentharbor.annasali.cloud

```text
Lane W (web), assignment W1 (revised 2026-12-07: AWS subdomain instead of Vercel). Work alone; do not spawn sub-agents. Continue on work/w1-site in ../torrent-harbor-web (your static page in site/ is the starting point). No emulator or phone.

Goal: Torrent Harbor gets its own product site at https://torrentharbor.annasali.cloud, separate from the owner's portfolio, on the same AWS account and DNS zone.

Read first (read-only; do not edit that repo): /Users/emumba/projects/personal/annas_portfolio_devops: README.md, terraform/ (route53.tf, cloudfront.tf, s3.tf, github_oidc.tf, providers.tf, variables.tf) and .github/workflows/deploy.yml. Facts from the coordinator's review: Route 53 zone annasali.cloud; an ACM certificate in us-east-1 already covers *.annasali.cloud; CloudFront + private S3 with OAC; a security-headers policy (HSTS preload with subdomains, CSP, DENY frames); Terraform Cloud org "Boogey", workspace "portfolio-prod"; the account's GitHub OIDC provider already exists.

1. Site: keep site/ plain static HTML/CSS (no framework, tracking, analytics or external fonts/CDNs). Remove the Vercel files (vercel.json, .vercelignore). Keep content accurate to accepted handoffs, the qBittorrent attribution and "not affiliated" note, licences and source link, and synthetic-fixture screenshots only. Add a Download section that is off by default (see 4).
2. Infra, in this repo under web/infra/ as its own Terraform root, never touching the portfolio's state: Terraform Cloud org "Boogey", new workspace "torrent-harbor-web-prod"; data sources for the annasali.cloud zone, the existing *.annasali.cloud certificate and the existing GitHub OIDC provider; new resources: private S3 bucket (OAC, encryption, versioning), CloudFront distribution with alias torrentharbor.annasali.cloud, a URL-rewrite function, a security-headers policy matching the portfolio's, a Route 53 alias record, and an OIDC deploy role scoped to aliannas2/torrent-harbor main that can only sync the site prefix and invalidate this distribution. Run `terraform fmt` and `terraform validate`; do not run apply. Prepare `terraform plan` and ask the owner to approve before any apply.
3. CI: .github/workflows/site.yml in this repo: on changes to site/**, sync to the bucket and invalidate, through the OIDC role (no AWS keys in GitHub).
4. APK hosting, decided by the owner, not by you: the APK stays out of Git and CI (it needs local native stages). Write scripts/publish_apk.sh that uploads a given APK and its .sha256 to s3://<bucket>/download/ with Content-Type application/vnd.android.package-archive and Content-Disposition attachment, and prints the URL. Do not run it. In the handoff, put this decision to the owner: (a) no download yet; (b) private: the APK served only under an unguessable path, not linked from the page, noindex (obscurity, not security); (c) public after the provider-pack licence review and with the corresponding GPL source offered. Explain that the provider pack was approved only for personal use and several providers record NOASSERTION licences.
5. Check local access read-only: `aws sts get-caller-identity` and `terraform login` status; never print or commit credentials. If either is missing, list the exact owner action.
Handoff docs/handoffs/<date>-W1.md: page structure, screenshots, infra summary, the plan output summary, owner decisions (apply, APK option), and the commands the owner runs. Push and verify with git ls-remote.
```

### R1: personal release build

```text
Lane N, assignment R1. Work alone; do not spawn sub-agents. Branch work/r1-release from origin/main in ../torrent-harbor-native. Read AGENTS.md (no fixed upstream keys, keystores and credentials out of Git), docs/AGENT-WORKFLOW.md ("Host resources"), .agents/skills/qbt-native-engine/SKILL.md, android/app/build.gradle and the Q3 and PH3 handoffs. Goal: a signed, non-debuggable realEngine release APK for the owner's daily personal use, built from the same code PH3 accepted.

1. Gradle: enable realEngineRelease (fakeEngine release stays disabled). Application ID io.github.aliannas2.torrentharbor (no suffix), so it installs next to the debug build. versionCode 3, versionName "1.0.0-mvp". Keep minify and resource shrinking off for this MVP release (JNI NativeBridge and kotlinx.serialization would need keep rules; note that as a follow-up). Debug-only code (ExportDebugActivity and similar) must stay out of release; check the merged manifest.
2. Signing: generate a new owner-only upload key with keytool (RSA 4096, 30-year validity) at ~/.config/torrent-harbor/release.jks, outside every Git checkout, with a random password stored in the macOS login keychain (`security add-generic-password -s torrent-harbor-release ...`). Gradle reads the keystore path and password from ~/.gradle/gradle.properties or environment variables (QBT_RELEASE_*), never from the repo; with no signing inputs the release task must fail with a clear message, not fall back to the debug key. Record the certificate SHA-256 (not the password) in the handoff. Tell the owner, in the handoff and in your final message, to back up release.jks and the keychain entry: losing them means updates can no longer be installed over this app.
3. Build: take the baseline lease as the heavy-job token (lane N, 45 min). Reuse the accepted stages read-only: engine ../torrent-harbor-native/build/m2-android/engine-stage, Python from the main checkout's build/packaged-search/python/stage, personal pack ../torrent-harbor-qa/build/q3/personal-stage. Do not rebuild the native stage. Run `android_engine.py apk` against the stages (matches_stage), scripts/apk_page_size.py, `apksigner verify --print-certs`, and `aapt dump badging` (debuggable must be absent, specialUse service type and permission present). Run the JVM suite once for the release variant if it exists, otherwise for realEngineDebug. Release the lease. Never run `./gradlew --stop`.
4. Do not install on the phone or the emulator: the phone belongs to the PH session. In the handoff, give the APK path and SHA-256 and a short PH4 smoke list: install next to the debug build, launch, engine Running (specialUse), one search, add and complete a small legal torrent, export, restart. Note that the release app is a separate app with its own data; the owner can uninstall the debug build later.
Handoff docs/handoffs/<date>-R1.md; push and verify with git ls-remote.
```

### U-T1: test debt

```text
Lane U, assignment U-T1 (small). Branch work/u-t1 from origin/main in ../torrent-harbor-ui. 1) androidTest LiveSettingsLogTest still waits for open-settings, settings-back and log-back, removed in UI-R0 (Q3 finding 2): move it to the current shell and Settings-hub tags so acceptance LOG-REDACT can pass. 2) Apply popupResourceIds() to the remaining AlertDialogs (confirm-recheck and the other confirm-*/ *-input/ share-* dialogs listed in docs/UI-TEST-TAGS.md) so acceptance needs no text fallback; update UI-TEST-TAGS.md and tell lane Q which selectors can drop their fallback. JVM tests and assembling the androidTest APKs are enough; no emulator needed (lane Q runs LOG-REDACT next time). Handoff docs/handoffs/<date>-U-T1.md.
```

### Q3: MVP candidate build and emulator acceptance

```text
Lane Q, assignment Q3. Branch work/q3-mvp from origin/main in ../torrent-harbor-qa (commit or stash nothing of others; your Q2 work is merged). User 12 stays lane Q's profile; never switch or create users.
1. Build once (take the baseline lease as the heavy-job token, lane Q, 90 min): restage the personal pack from main's manifest (Bitsearch now enabled by default) with `python3 scripts/stage_personal_search.py ../torrent-harbor-providers/build/p1/final-input build/q3/personal-stage`; reuse N4's engine stage read-only from ../torrent-harbor-native/build/m2-android/engine-stage (main's native patches equal N4's; verify with `android_engine.py apk`), and the main checkout's build/packaged-search/python/stage. Assemble realEngine and fakeEngine debug plus androidTest APKs. Push a short partial handoff with the realEngine APK path and SHA-256 at once: PH3 is waiting for it.
2. Install in user 12 (`install -r --user 12`). With N4 the engine runs as specialUse on API 34+, so the dataSync budget no longer blocks it: confirm `dumpsys activity services <package>` shows the specialUse type, then run `--only CLEAN` and the steps Q2 left blocked (A07, A08, A14, SEARCH, SEARCH-REAL, THEME, LOG-UI, ADD-INPUT, LOG-REDACT).
3. F3 device checks: "Big Buck Bunny" keeps showing rows past 45 s and ends Done (no Failed); an Anime search sends only animetosho|nekobt|nyaasi; the same query within 5 minutes shows "Results from …" and Refresh works. Record search timings for the three PH1 queries.
4. N4 check: kill the engine process (`am force-stop`) after at least 2 minutes of an active owned download and confirm progress resumes from close to where it was.
Release the lease and stop the emulator when done. Append to docs/ACCEPTANCE-LOG.md; handoff docs/handoffs/<date>-Q3.md with a clear MVP verdict for the emulator.
```

### PH3: MVP candidate on the phone

```text
Lane Q (phone), assignment PH3, in your phone worktree on new branch work/ph3-phone from origin/main. Same rules as PH1/PH2.
0. If the PH2 soak is still running on Build B: collect it now as PH2 describes (whatever duration it reached) and record it in your PH3 handoff; the dataSync limit is already proven on the emulator, and N4 replaces it.
1. Wait until Q3's handoff on origin/work/q3-mvp names the MVP realEngine APK and SHA-256; verify the hash and install it with `install -r` (data kept). Confirm the engine service type is specialUse.
2. Search: rerun the three PH1 queries plus one anime query with all enabled providers; record first row, end time, rows and outcome (target: well under PH1's 26–45 s; no Failed). Repeat one query within 5 minutes to see the cached results.
3. Force-stop checkpoint: download a legal torrent for at least 3 minutes, force-stop, relaunch; record progress before and after (target: rollback of at most about a minute of transfer).
4. Soak, two sessions as in PH2: baseline now (service type, PID, battery), tell the owner the earliest collection time (+7 h), end your turn; collect when the owner reconnects. Target: engine still running after 7 h, no FGS timeout.
Handoff docs/handoffs/<date>-PH3.md with an MVP verdict for the phone; ACCEPTANCE-LOG section; push and verify.
```

### Independent review (lane R, optional)

```text
Review branch <branch> of /Users/emumba/projects/personal/qbittorrent-android (origin aliannas2/torrent-harbor) against origin/main. Read AGENTS.md and the assignment's prompt in docs/AGENT-KICKOFF.md, but not the worker's handoff conclusions. Check correctness, the security rules in AGENTS.md (loopback, authentication, TLS, no fixed credentials, no secrets in evidence), lane ownership in docs/AGENT-WORKFLOW.md, and whether the tests actually exercise the exit criteria. Report findings ranked by severity with file:line and a concrete failure scenario. Do not edit files.
```

## Worker handoff

**Owner direction (2026-12-02): MVP for personal use first.** The first goal is a complete, working app on the owner's own phone, with most search plugins working, good search results and a good-enough UI. Only the owner uses it initially. For MVP work:
- Warnings that do not affect functionality (lint, deprecation, Gradle/AGP version notices, pre-existing warnings) are not fixed now. Do not spend time on them; just list their count in the handoff.
- Prefer working end-to-end behaviour over polish. Polish, accessibility passes, 16 KB devices and broader device coverage come after the MVP.
- The security rules in AGENTS.md still apply in full (loopback, authentication, TLS verification, no fixed credentials, no secrets in evidence).

Before editing, check the current branch, worktree and existing changes. Preserve unrelated work. Use the assignment ID in commit subjects. Update the runbook or contract you changed. Write **one file per package** at `docs/handoffs/YYYY-MM-DD-<ID>.md`, including for interrupted or blocked packages. Do not append to IMPLEMENTATION-LOG.md. Update docs/ACCEPTANCE-LOG.md only when actually executing acceptance IDs. The coordinator owns priorities, PROJECT-STATUS.md and this file.

```text
# YYYY-MM-DD — <assignment ID> — <ready for review | partial | blocked>
Lane, branch, worktree and starting revision; implementation commit(s):
Delivered and exit criteria met:
Cross-lane commits (path and reason), and new or changed test tags:
Skills applied and the check they informed:
Verification: command, environment, exit/result, counts, APK SHA-256, redacted evidence path under build/.
Screens changed: golden or screenshot paths (lane U and F).
Device time used, or lease still needed:
Failed or unrun checks and reason:
Warnings: count only; detail only those that affect functionality (MVP rule above).
Next executable step; owner decision only if required:
```

Put large outputs under ignored build/. The committed summary must be enough to review without those files. End the chat with one receipt: assignment ID, lane, branch, final HEAD, outcome and handoff path. Push with `git push -u origin HEAD` and verify with `git ls-remote origin refs/heads/<branch>`. Never merge into main yourself.

## New coordinator session

```text
You are the project coordinator for Torrent Harbor, the owner's personal Android app that embeds the real qBittorrent 5.3.0 engine. Main checkout: /Users/emumba/projects/personal/qbittorrent-android (origin aliannas2/torrent-harbor). Do not spawn sub-agents.

Read, in order: AGENTS.md, docs/PROJECT-STATUS.md (especially "MVP goal and order" and "Coordinator handover"), docs/AGENT-WORKFLOW.md, docs/AGENT-KICKOFF.md, .agents/skills/avd-screen-loop/SKILL.md. Then run the "Coordinator resume" checks in PROJECT-STATUS and `./scripts/avd-mcp.sh lease`.

Your job: review worker handoffs in docs/handoffs/ against their prompt's exit criteria and the actual diff; merge accepted branches into main (--no-ff) after rerunning the tests on the merged tree; push main; add one index line to docs/IMPLEMENTATION-LOG.md; keep PROJECT-STATUS and AGENT-KICKOFF current (AGENT-KICKOFF holds only open, self-gating prompts); give the owner short paste-ready prompts for the worker chats (Copilot and Codex in VS Code); flag only decisions that are the owner's; watch Mac load before suggesting parallel work. Do not write product code yourself; small integration, tooling or doc fixes are fine. Follow the MVP direction: working behaviour first, non-functional warnings are only counted. Security rules in AGENTS.md always apply.

Start by telling me: what is open, what you would merge next, and which prompts I should paste now.
```

After that, for a single handoff:

```text
Review the handoff <ID> on branch <branch> against its exit criteria and actual Git changes, merge if accepted, update the snapshot, and give me the next prompt for that lane. Flag any decision needed from me.
```
