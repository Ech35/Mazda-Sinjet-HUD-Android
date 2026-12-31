"""Run offline checks with Python 3.9+ and JDK 17. Does not connect to a HUD."""
import argparse
import hashlib
from pathlib import Path
import subprocess
import tempfile
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
APPS = {
    "bridge": ("MazdaHUD_2.0.2a.apk", "603a185367c6e9b9abe550c319a25a72116d0668d6ba4a39600dff5ea76d4f2f"),
    "assistant": ("MazdaAssistant_0.6.0.apk", "ca20c1c79f8989e89be3550cf0c371518fef639807b0e08e3bd7f246be933f3f"),
}
PDF_HASH = "6679b37d4dde15fdcf989e04968ad08847bb59b87f4edbb47f69a6e6c78ce1e3"


def require(value, reason):
    if not value:
        raise RuntimeError(reason)


def test_java(app):
    package = "cn.sinjet.hudbridge"
    src = ROOT / app / "app/src/main/java/cn/sinjet/hudbridge"
    tests = ROOT / app / "tools"
    # Extract only these pure functions, without stubbing Android's broadcast stack.
    receiver = (src / "AmapAutoReceiver.java").read_text(encoding="utf-8")
    methods = []
    for name in ("int normalizeTurnIcon", "int[] toSimpleLanes", "int[] laneGroup"):
        if app == "bridge" and name == "int normalizeTurnIcon":
            methods.append("    private static int normalizeTurnIcon(int x){return Guidance.icon(x,300,false,false);}")
            continue
        start = receiver.index("    private static " + name + "(")
        end = receiver.index("\n    }", start) + 6
        methods.append(receiver[start:end])
    with tempfile.TemporaryDirectory() as work:
        probe = Path(work) / "Probe.java"
        probe.write_text("package " + package + ";\nclass Probe {\n" +
                         "\n".join(methods) + """
    public static void main(String[] args) {
        HudProtocol hud = new HudProtocol(bytes -> System.out.println(
            java.util.HexFormat.of().withUpperCase().formatHex(bytes)));
        hud.navigationRunning(true);
        hud.turn(4, 300);
        hud.lanesSimple(toSimpleLanes(new int[]{1,31,55}));
        for (int x : new int[]{1,16,17,18,19,20,65,66,999})
            System.out.println(normalizeTurnIcon(x));
        for (int x=0; x<=63; x++) {
            int[] a=laneGroup(x,false), b=laneGroup(x,true);
            System.out.println(x+","+a[0]+","+a[1]+","+b[0]+","+b[1]);
        }
    }
}
""", encoding="utf-8")
        sources = [src/"HudProtocol.java", src/"LatestFrameQueue.java", probe]
        if app == "bridge":
            sources.append(src/"Guidance.java")
        if app == "assistant":
            # Only the monotonic clock is stubbed for the vehicle parser.
            clock = Path(work) / "SystemClock.java"
            clock.write_text("package android.os; public class SystemClock {"
                             "public static long elapsedRealtime(){return 12345L;}}", encoding="utf-8")
            sources += [src/"HudFrameDecoder.java", src/"VehicleTelemetryParser.java",
                        src/"VehicleSnapshot.java", clock]
        harnesses = sorted(tests.glob("*Harness.java"))
        subprocess.run(["javac", "-encoding", "UTF-8", "-d", work, *sources, *harnesses], check=True)
        for file in harnesses:
            subprocess.run(["java", "-cp", work, package+"."+file.stem], check=True)
        lines = subprocess.check_output(["java", "-cp", work, package+".Probe"], text=True).splitlines()
        require(lines[:3] == ["FF550301E001E5", "FF55070100042C01000039",
                              "FF55060111030001011D"], app+" frames")
        require(lines[3:12] == list("1 16 11 12 8 9 4 5 1".split()), app+" turns")
        fixture = (ROOT/"docs/lanes.csv").read_text(encoding="utf-8").splitlines()[1:]
        require(len(fixture) == 64 and lines[12:] == fixture, app+" lane fixture mismatch")
        print(app, "3 frames, 9 turns and 64 lane pairs OK")


def compare_apk(app, folder):
    filename, sha = APPS[app]
    apk = folder / filename
    require(hashlib.sha256(apk.read_bytes()).hexdigest() == sha, "unexpected APK "+filename)
    rebuilt = ROOT/app/"app/build/outputs/apk/release/app-release-unsigned.apk"
    signatures = {"META-INF/MANIFEST.MF", "META-INF/HUDBRIDG.SF", "META-INF/HUDBRIDG.RSA"}
    with ZipFile(apk) as orig, ZipFile(rebuilt) as local:
        require(set(orig.namelist()) - signatures == set(local.namelist()), app+" entries")
        for name in local.namelist():
            require(orig.read(name) == local.read(name), app+" different entry: "+name)
        print(app, len(local.namelist()), "unsigned payload entries match the release")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--apk-dir", type=Path, help="compare local release builds with both downloaded APKs")
    args = parser.parse_args()
    require(hashlib.sha256((ROOT/"docs/amap/AmapAuto-20180813.pdf").read_bytes()).hexdigest()
            == PDF_HASH, "AMap document changed")
    for project in APPS:
        test_java(project)
        if args.apk_dir:
            compare_apk(project, args.apk_dir)
