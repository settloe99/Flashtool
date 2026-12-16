# unyaffs 0.9.7

## Component information

- Component: unyaffs
- Version: 0.9.7
- Licence: GPL-2.0-only
- Purpose: Extraction of YAFFS2 filesystem images
- Integration: Separately executed native utility

## Corresponding source

Original source archive:

https://deb.debian.org/debian/pool/main/u/unyaffs/unyaffs_0.9.7.orig.tar.gz

SHA-256:

099ee9e51046b83fe8555d7a6284f6fe4fbae96be91404f770443d8129bd8775

The original source archive is retained in this directory
without modifications.

The GPLv2 licence is provided in COPYING and within the
original source archive. Original copyright notices are
retained in the source files.

## macOS ARM64 build

The Flashtool Community RC3 executable is compiled directly
from the retained source archive.

Build requirements:

- Apple Xcode or Command Line Tools
- macOS SDK
- Clang
- Make

From the Flashtool repository root, run:

    bash scripts/build-unyaffs-macos-arm64.sh

Build configuration:

- Architecture: ARM64
- Minimum macOS deployment target: 11.0
- Optimisation: -O2
- Source modifications: None

The executable is subsequently signed as part of the
Flashtool macOS application packaging process.

## Validation

Basic extraction has been verified using synthetic YAFFS2
images, with extracted file contents compared byte-for-byte
against the originals.

Actual runtime compatibility with macOS 11 and secure
handling of arbitrary untrusted filesystem images have
not yet been established.

## Distribution

Public binary releases must provide the applicable licence
and corresponding source in accordance with the GPLv2
distribution requirements.

This record applies to the rebuilt macOS ARM64 executable.
The provenance and licensing of the existing Windows and
Linux executables require separate verification.