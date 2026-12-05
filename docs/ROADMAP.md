# Roadmap

## M0 — Repository and app scaffold
- [x] Create Android project layout
- [x] Add Kotlin launcher shell
- [x] Add C++ JNI bridge
- [x] Document architecture and dependency inventory
- [ ] Generate and commit Gradle wrapper
- [ ] Build debug APK in CI
- [ ] Install and launch on a physical ARM64 device

## M1 — Device capability and diagnostics
- [ ] Read ABI, Android version, RAM, storage, Vulkan API/device/driver information
- [ ] Add structured log collection
- [ ] Add safe storage and runtime directory management
- [ ] Add device capability report export

## M2 — Runtime package manager
- [ ] Define signed runtime manifest format
- [ ] Verify SHA-256 before extraction
- [ ] Reject path traversal and unsupported archive entry types
- [ ] Extract to staging and activate atomically
- [ ] Support rollback and interrupted-download recovery

## M3 — Linux/Wine foundation
- [ ] Select and pin one ARM64 userspace
- [ ] Validate libc and loader compatibility
- [ ] Integrate Wine WoW64 from a traceable upstream source
- [ ] Implement prefix creation and health checks

## M4 — CPU and graphics
- [ ] Integrate pinned Box64 build
- [ ] Validate Vulkan host capabilities
- [ ] Integrate DXVK and test supported D3D9/10/11 cases
- [ ] Evaluate VKD3D-Proton and D3D12 device requirements
- [ ] Add a documented fallback matrix

## M5 — User experience and game profiles
- [ ] Game library and executable picker
- [ ] Per-game profiles
- [ ] Touch/gamepad mapping
- [ ] Resolution and display controls
- [ ] Performance overlay and frame-time logging

## Release gate

A release is not considered functional until a clean install, runtime verification, prefix creation, test application launch, log capture, and repeat-launch test pass on the declared device matrix.
