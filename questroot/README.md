# QuestRoot

QuestRoot is a standalone diagnostic app for Meta Quest. It reads the installed Android build, device codename, kernel release, app UID, and common root-binary paths.

## Important result for this headset

The user-provided Quest 3 build is:

`53145330037100520` (Horizon OS v2.10.0).

The public ROOTBEER-Lantern README currently lists Quest 3 build `53145330034700520` as patched. It reports only older, specific Quest 3 kernel profiles and says other kernel releases are refused. The user's build is newer than that patched build. Therefore this project does not bundle or launch Lantern and does not claim that the user's build is rootable.

Source: https://github.com/mlsplays/ROOTBEER-Lantern

Firmware archive reference:
https://cocaine.trade/Quest_3_firmware.html

## What QuestRoot checks

- Android build ID and display build.
- Quest device codename, model and product.
- Kernel release string.
- UID of the QuestRoot app process.
- Presence of common `su` paths.

QuestRoot does not attempt to execute `su`, request root permission, exploit the kernel, change SELinux, patch boot images, flash partitions, or downgrade firmware. A root binary path by itself is not treated as proof of root.

## Build

This is a standard Android Gradle project, built with Java 17 and Android Gradle Plugin 8.6.1. The APK is created by the `QuestRoot APK` GitHub Actions workflow.
