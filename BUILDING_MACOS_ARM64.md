# Building Flashtool Community RC3

## Supported build environment

- macOS on Apple Silicon
- Xcode Command Line Tools
- Python 3
- Java 17
- Gradle 7.4.2, supplied through the Gradle wrapper

## Prepare pinned build inputs

From the repository root:

    python3 tools/prepare-flashtool-arm64-build.py

A new builder requires the exact verified ADB, Fastboot and libusb
inputs, supplied using the --native-source option.

The preparation helper downloads and verifies the pinned Temurin JDK.
It verifies the source-built unyaffs executable separately.

To rebuild unyaffs from its retained source archive:

    bash scripts/build-unyaffs-macos-arm64.sh

Do not change a native binary fingerprint without investigating
and validating the resulting executable.

## Test and assemble

    git diff --check
    bash ./gradlew :Flashtool:test
    bash ./gradlew :Flashtool:installDist

## Launch

    open Flashtool/build/install/Flashtool/FlashTool.app

Public distribution builds must not include development-only
rooting resources.

Dependency versions are recorded in Flashtool/gradle.lockfile.
See THIRD_PARTY_NOTICES.md and THIRD_PARTY_JARS_RC3.csv
for component licensing and provenance information.
