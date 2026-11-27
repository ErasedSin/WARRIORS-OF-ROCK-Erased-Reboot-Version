"""Builds the Android APK without Gradle.

SDL3's Java activity and ours go through javac and d8, the manifest and
resources through aapt2, and the native libraries (the SDK, SDL3, the C++
runtime and the game's libmain.so) are stripped and added under
lib/arm64-v8a. The APK is then aligned and signed with a debug key.

Usage: python build_apk.py [--out DIR]
Paths come from the environment when they differ from this machine's:
ANDROID_SDK, JAVA_HOME, NDK_VERSION, SDL_JAVA, REX_SDK_LIB, GAME_LIB.
"""

import argparse
import os
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent

ANDROID_SDK = Path(os.environ.get("ANDROID_SDK", r"C:\Android\sdk"))
JAVA_HOME = Path(os.environ.get("JAVA_HOME", r"C:\Android\jdk17"))
NDK = ANDROID_SDK / "ndk" / os.environ.get("NDK_VERSION", "27.3.13750724")
BUILD_TOOLS = ANDROID_SDK / "build-tools" / "34.0.0"
ANDROID_JAR = ANDROID_SDK / "platforms" / "android-34" / "android.jar"
SDL_JAVA = Path(os.environ.get(
    "SDL_JAVA", r"C:\dev\rexglue-sdk-dbz\thirdparty\sdl3\android-project\app\src\main\java"))
REX_SDK_LIB = Path(os.environ.get(
    "REX_SDK_LIB", r"C:\dev\rexglue-sdk-dbz\out\install\android-arm64\lib"))
GAME_LIB = Path(os.environ.get("GAME_LIB", ROOT / "out" / "build" / "android-arm64"))

NDK_BIN = NDK / "toolchains" / "llvm" / "prebuilt" / "windows-x86_64"
LIBCXX = NDK_BIN / "sysroot" / "usr" / "lib" / "aarch64-linux-android" / "libc++_shared.so"
STRIP = NDK_BIN / "bin" / "llvm-strip.exe"

# Loaded by ReWorActivity in this order; the GPU plugin is opened by the runtime.
NATIVE_LIBS = [
    LIBCXX,
    REX_SDK_LIB / "libSDL3.so",
    REX_SDK_LIB / "librexruntime.so",
    REX_SDK_LIB / "librexgpu-xenos.so",
    GAME_LIB / "libmain.so",
]


def tool(name):
    for ext in (".exe", ".bat", ""):
        path = BUILD_TOOLS / (name + ext)
        if path.exists():
            return str(path)
    sys.exit(f"missing build tool: {name} in {BUILD_TOOLS}")


def run(args):
    print(">", " ".join(str(a) for a in args[:4]), "...")
    env = dict(os.environ, JAVA_HOME=str(JAVA_HOME))
    env["PATH"] = str(JAVA_HOME / "bin") + os.pathsep + env.get("PATH", "")
    subprocess.run([str(a) for a in args], check=True, env=env)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", default=str(ROOT / "out" / "android"))
    args = parser.parse_args()
    out = Path(args.out)
    work = out / "work"
    if work.exists():
        shutil.rmtree(work)
    classes = work / "classes"
    dex = work / "dex"
    libs = work / "lib" / "arm64-v8a"
    for folder in (classes, dex, libs):
        folder.mkdir(parents=True)

    for lib in NATIVE_LIBS:
        if not lib.exists():
            sys.exit(f"missing native library: {lib}")

    sources = sorted(SDL_JAVA.rglob("*.java")) + sorted((HERE / "src").rglob("*.java"))
    run([JAVA_HOME / "bin" / "javac.exe", "-source", "11", "-target", "11", "-nowarn",
         "-encoding", "UTF-8", "-classpath", ANDROID_JAR, "-d", classes] + sources)
    run([tool("d8"), "--release", "--min-api", "29", "--lib", ANDROID_JAR,
         "--output", dex] + sorted(classes.rglob("*.class")))

    run([tool("aapt2"), "compile", "--dir", HERE / "res", "-o", work / "res.zip"])
    unsigned = work / "unsigned.apk"
    run([tool("aapt2"), "link", "-I", ANDROID_JAR, "--manifest", HERE / "AndroidManifest.xml",
         "-o", unsigned, work / "res.zip"])

    for lib in NATIVE_LIBS:
        target = libs / lib.name
        run([STRIP, "--strip-debug", "-o", target, lib])

    with zipfile.ZipFile(unsigned, "a", zipfile.ZIP_DEFLATED) as apk:
        apk.write(dex / "classes.dex", "classes.dex")
        for lib in sorted(libs.iterdir()):
            apk.write(lib, f"lib/arm64-v8a/{lib.name}")

    aligned = work / "aligned.apk"
    run([tool("zipalign"), "-p", "-f", "4", unsigned, aligned])

    keystore = out / "debug.keystore"
    if not keystore.exists():
        run([JAVA_HOME / "bin" / "keytool.exe", "-genkeypair", "-keystore", keystore,
             "-storepass", "android", "-keypass", "android", "-alias", "androiddebugkey",
             "-keyalg", "RSA", "-keysize", "2048", "-validity", "10000",
             "-dname", "CN=Android Debug,O=Android,C=US"])
    apk_path = out / "Erased-Reboot-Version-android.apk"
    run([tool("apksigner"), "sign", "--ks", keystore, "--ks-pass", "pass:android",
         "--out", apk_path, aligned])
    print(f"APK: {apk_path} ({apk_path.stat().st_size / 1e6:.1f} MB)")


if __name__ == "__main__":
    main()
