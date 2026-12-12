#!/usr/bin/env bash
# Decides whether a UI test attempt passed, failed, or stalled on infrastructure.
#
#   scripts/ui-test-gate.sh verdict <attempt-dir> <floor>   prints pass | fail | infra
#   scripts/ui-test-gate.sh gate <floor> <attempt-1-dir> [<attempt-2-dir>]
#   scripts/ui-test-gate.sh --self-test
#
# The hosted emulator sometimes stalls: it misses the boot timeout, or adb loses
# the device in the middle of a run. ci.yml retries those, once, and nothing
# else. A test that fails is a real failure and is never retried.
#
#   pass   Gradle exited 0 and the JUnit XML counts at least <floor> tests,
#          none failed, none errored, none skipped. A run that executes no
#          tests also exits 0, so the floor is what makes "green" mean something.
#   fail   a test failed or errored, or Gradle failed for any reason not listed
#          as a stall (a build error, an app crash), or too few tests ran.
#   infra  the emulator never ran the tests (no "started" marker), or Gradle
#          failed with no failed test and its log shows a known device stall.
#
# `gate` passes when attempt 1 passed, or when attempt 1 stalled and attempt 2
# passed; the stall is then reported as a warning, never hidden.
set -euo pipefail

python3 -I - "$@" <<'PY'
import glob, os, re, shutil, sys, tempfile
import xml.etree.ElementTree as ET

# Device and adb failures that say nothing about the code under test.
STALLS = [
    r"device offline",
    r"device '[^']*' not found",
    r"No connected devices",
    r"ShellCommandUnresponsiveException",
    r"AdbCommandRejectedException",
    r"TimeoutException.*(adb|device|install)",
    r"INSTALL_FAILED_INSUFFICIENT_STORAGE",
    r"error: closed",
    r"cannot connect to daemon",
    # Maven Central or Google's Maven refused a download (rate limit or outage)
    # while Gradle resolved the test dependencies: no test ran because of it.
    r"(Received status code|Server returned HTTP response code:) (429|50[0234])",
]
STALL_RE = re.compile("|".join(STALLS), re.IGNORECASE)


def counts(d):
    """Unique test cases by (classname, name), the worst result of each, and unreadable reports.

    A case in two reports counts once, so a copied report cannot lift a run over the floor.
    """
    rank = {"passed": 0, "skipped": 1, "failed": 2}
    cases, malformed, suite_failed = {}, [], 0
    for path in sorted(glob.glob(os.path.join(d, "results", "**", "*.xml"), recursive=True)):
        try:
            root = ET.parse(path).getroot()
        except ET.ParseError:
            malformed.append(os.path.relpath(path, d))
            continue
        suites = [root] if root.tag == "testsuite" else list(root.iter("testsuite"))
        for s in suites:
            suite_failed += int(s.get("failures", 0)) + int(s.get("errors", 0))
        for tc in root.iter("testcase"):
            key = (tc.get("classname", ""), tc.get("name", ""))
            if tc.find("failure") is not None or tc.find("error") is not None:
                state = "failed"
            elif tc.find("skipped") is not None:
                state = "skipped"
            else:
                state = "passed"
            if rank[state] > rank.get(cases.get(key), -1):
                cases[key] = state
    failed = sum(1 for v in cases.values() if v == "failed")
    # A suite can report an error (a crashed runner) with no failing test case.
    if not failed and suite_failed:
        failed = suite_failed
    skipped = sum(1 for v in cases.values() if v == "skipped")
    return len(cases), failed, skipped, malformed


def verdict(d, floor):
    """Returns (verdict, reason)."""
    if not os.path.exists(os.path.join(d, "started")):
        return "infra", "the emulator never reached the test script (boot timeout or emulator crash)"
    try:
        code = int(open(os.path.join(d, "exit-code")).read().strip())
    except (OSError, ValueError):
        code = None
    tests, failed, skipped, malformed = counts(d)
    if failed:
        return "fail", f"{failed} test(s) failed out of {tests}"
    if malformed:
        return "fail", f"unreadable test report(s): {', '.join(malformed)}"
    if code == 0:
        if tests < floor:
            return "fail", f"only {tests} test(s) ran, the floor is {floor}"
        if skipped:
            return "fail", f"{skipped} test(s) skipped"
        return "pass", f"{tests} test(s) passed"
    log = ""
    try:
        log = open(os.path.join(d, "gradle.log"), errors="replace").read()
    except OSError:
        pass
    m = STALL_RE.search(log)
    if m:
        return "infra", f"Gradle failed with no failed test, on a device stall: {m.group(0)!r}"
    return "fail", f"Gradle exited {code} with no failed test and no known device stall in its log"


def summary(text):
    print(text)
    path = os.environ.get("GITHUB_STEP_SUMMARY")
    if path:
        with open(path, "a", encoding="utf-8") as f:
            f.write(text + "\n")


def gate(floor, dirs):
    v1, why1 = verdict(dirs[0], floor)
    summary(f"UI tests, attempt 1: {v1} ({why1})")
    if v1 == "pass":
        return 0
    if v1 == "fail":
        print("::error title=UI tests failed::" + why1)
        return 1
    if len(dirs) < 2 or not os.path.isdir(dirs[1]):
        print("::error title=UI tests stalled::attempt 1 stalled and no retry ran: " + why1)
        return 1
    v2, why2 = verdict(dirs[1], floor)
    summary(f"UI tests, attempt 2 (retry after a stall): {v2} ({why2})")
    if v2 == "pass":
        print("::warning title=Emulator stall::attempt 1 stalled and the retry passed: " + why1)
        return 0
    print(f"::error title=UI tests {'stalled twice' if v2 == 'infra' else 'failed'}::" + why2)
    return 1


def self_test():
    tmp = tempfile.mkdtemp()
    def suite(*cases):
        body = "".join(f'<testcase classname="c" name="{n}">{inner}</testcase>' for n, inner in cases)
        return f'<testsuite name="s" tests="{len(cases)}">{body}</testsuite>'

    xml_ok = suite(("a", ""), ("b", ""))
    xml_bad = suite(("a", ""), ("b", "<failure/>"))
    xml_skip = suite(("a", ""), ("b", "<skipped/>"))
    xml_one = suite(("a", ""))
    xml_crash = '<testsuite name="s" tests="0" failures="0" errors="1"/>'

    def make(name, started=True, code=None, log="", xml=None, extra=None):
        d = os.path.join(tmp, name)
        os.makedirs(os.path.join(d, "results", "debug"))
        if started:
            open(os.path.join(d, "started"), "w").close()
        if code is not None:
            open(os.path.join(d, "exit-code"), "w").write(str(code))
        open(os.path.join(d, "gradle.log"), "w").write(log)
        if xml:
            open(os.path.join(d, "results", "debug", "TEST-x.xml"), "w").write(xml)
        if extra:
            open(os.path.join(d, "results", "debug", "TEST-y.xml"), "w").write(extra)
        return d

    cases = [
        ("pass", make("pass", code=0, xml=xml_ok), "pass"),
        ("no boot", make("noboot", started=False), "infra"),
        ("adb offline", make("offline", code=1, log="error: device offline"), "infra"),
        ("no device", make("nodevice", code=1, log="DeviceException: No connected devices!"), "infra"),
        ("test failure", make("testfail", code=1, xml=xml_bad), "fail"),
        ("test failure beside a stall", make("both", code=1, log="device offline", xml=xml_bad), "fail"),
        ("build error", make("builderr", code=1, log="e: Unresolved reference: foo"), "fail"),
        ("repository 429", make("r429", code=1, log="Could not GET 'https://repo.maven.apache.org/x.pom'. Received status code 429 from server: Too Many Requests"), "infra"),
        ("repository 404", make("r404", code=1, log="Could not GET 'https://repo.maven.apache.org/x.pom'. Received status code 404 from server"), "fail"),
        ("test failure beside a 429", make("fail429", code=1, log="Received status code 429 from server", xml=xml_bad), "fail"),
        ("zero tests", make("zero", code=0), "fail"),
        ("skipped test", make("skip", code=0, xml=xml_skip), "fail"),
        ("valid report beside a truncated one", make("trunc", code=0, xml=xml_ok, extra=xml_ok[:40]), "fail"),
        ("crashed suite with no test case", make("crash", code=0, xml=xml_ok, extra=xml_crash), "fail"),
    ]
    bad = 0
    for name, d, want in cases:
        got, why = verdict(d, 1)
        ok = got == want
        bad += not ok
        print(f"{'ok  ' if ok else 'FAIL'} {name}: want {want}, got {got} ({why})")
    # The same one-case report twice is one test, so a floor of 2 fails.
    got, why = verdict(make("dup", code=0, xml=xml_one, extra=xml_one), 2)
    ok = got == "fail"
    bad += not ok
    print(f"{'ok  ' if ok else 'FAIL'} duplicate report under floor 2: want fail, got {got} ({why})")
    # gate: stall then pass passes; stall then fail fails; stall with no retry fails; fail never retries.
    gates = [
        ([cases[1][1], cases[0][1]], 0),
        ([cases[1][1], cases[4][1]], 1),
        ([cases[2][1]], 1),
        ([cases[4][1], cases[0][1]], 1),
        ([cases[0][1]], 0),
    ]
    saved = os.environ.pop("GITHUB_STEP_SUMMARY", None)
    for dirs, want in gates:
        got = gate(1, dirs)
        ok = got == want
        bad += not ok
        print(f"{'ok  ' if ok else 'FAIL'} gate {[os.path.basename(x) for x in dirs]}: want {want}, got {got}")
    if saved is not None:
        os.environ["GITHUB_STEP_SUMMARY"] = saved
    shutil.rmtree(tmp)
    print("self-test " + ("passed" if not bad else f"FAILED ({bad})"))
    return 1 if bad else 0


args = sys.argv[1:]
if args == ["--self-test"]:
    sys.exit(self_test())
if len(args) == 3 and args[0] == "verdict":
    v, why = verdict(args[1], int(args[2]))
    print(why, file=sys.stderr)
    print(v)
    sys.exit(0)
if len(args) in (3, 4) and args[0] == "gate":
    sys.exit(gate(int(args[1]), args[2:]))
print(__doc__ or "usage: ui-test-gate.sh verdict <dir> <floor> | gate <floor> <dir1> [<dir2>] | --self-test",
      file=sys.stderr)
sys.exit(2)
PY
