# Device diagnostics (M1)

The launcher reports the host device's basic Android capabilities and enumerates Vulkan physical devices through the Android Vulkan loader.

## Android-side values

- Manufacturer and model from Android Build information
- Android release and API level
- Supported ABI list
- Total and currently available RAM from ActivityManager
- Low-memory state
- Available bytes on the app's files volume

The storage figure is the available space on the volume containing the app's private files directory. It is not a claim about all shared or removable storage.

## Vulkan-side values

- Vulkan loader availability and loader API version (when exposed)
- Physical-device name and type
- Vendor ID and device ID
- Physical-device Vulkan API version
- Raw driverVersion field reported by the Vulkan driver
- Presence of graphics and compute queue families
- Presence of VK_KHR_swapchain
- Count of enumerated device extensions

The raw driverVersion field is implementation-defined; it is not decoded into a marketing driver version.

## Limits

- This is capability discovery, not a Vulkan rendering benchmark.
- It does not prove that DXVK or VKD3D-Proton will work.
- It does not identify every driver bug or Android vendor limitation.
- No alternative Mesa driver is installed or selected.
- Results must be captured from physical target devices before compatibility claims are made.

## Next validation

1. Build the debug APK in CI.
2. Install on an ARM64 Android device.
3. Confirm that the diagnostics screen opens even when Vulkan enumeration fails.
4. Capture device report and logcat on the MediaTek/Mali target.
5. Compare reported GPU/API/extensions with vendor device information.
