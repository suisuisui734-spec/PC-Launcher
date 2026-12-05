# Runtime payloads

Large binary runtime archives are intentionally not committed to this repository.

Each future runtime package must have a machine-readable manifest containing:
- runtime ID and version
- upstream source and exact commit/tag
- supported ABI and libc
- archive format
- SHA-256
- license and notices
- required files and post-extraction validation checks

Do not place unverified archives in this directory. The installer must extract to a staging directory, reject unsafe paths and unsupported entry types, validate permissions, then atomically activate the runtime.
