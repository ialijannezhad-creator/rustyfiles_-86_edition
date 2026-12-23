# Windows x86 port: feasibility stage

This fork is investigating whether RustyFiles can be built for **32-bit Windows (i686)**.

## Current status

- The upstream project currently publishes Windows x64 and ARM64 builds.
- This branch adds a GitHub Actions feasibility check for `i686-pc-windows-msvc`.
- The check compiles the Windows application and its helper crates without changing the upstream application source.
- A green `cargo check` is only a first milestone. It does **not** prove that a release executable runs on Windows 10 32-bit.

## Why this is a probe, not a finished port

RustyFiles uses GPUI and a large Windows-specific dependency graph. Some dependencies may assume a 64-bit target or lack 32-bit Windows support. The workflow is intended to identify the first concrete compiler or linker blockers before any invasive changes are attempted.

## Next milestones

1. Pass the i686 compile check.
2. Build all required executables and DLLs for i686.
3. Package a portable ZIP with the correct runtime files.
4. Test it on a real Windows 10 32-bit installation.

No compatibility claim should be made until the final runtime test succeeds.
