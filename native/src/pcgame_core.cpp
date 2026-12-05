#include <jni.h>
#include <vulkan/vulkan.h>

#include <cstdint>
#include <iomanip>
#include <sstream>
#include <string>
#include <vector>

namespace {
std::string versionString(uint32_t version) {
    std::ostringstream out;
    out << VK_VERSION_MAJOR(version) << "."
        << VK_VERSION_MINOR(version) << "."
        << VK_VERSION_PATCH(version);
    return out.str();
}

std::string deviceTypeString(VkPhysicalDeviceType type) {
    switch (type) {
        case VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU: return "Integrated GPU";
        case VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU: return "Discrete GPU";
        case VK_PHYSICAL_DEVICE_TYPE_VIRTUAL_GPU: return "Virtual GPU";
        case VK_PHYSICAL_DEVICE_TYPE_CPU: return "CPU / software";
        default: return "Other / unknown";
    }
}

bool hasExtension(const std::vector<VkExtensionProperties>& extensions,
                  const char* name) {
    for (const auto& extension : extensions) {
        if (std::string(extension.extensionName) == name) return true;
    }
    return false;
}
}  // namespace

extern "C"
JNIEXPORT jstring JNICALL
Java_com_pcgame_launcher_NativeBridge_engineStatus(JNIEnv* env, jobject /* thiz */) {
    std::ostringstream report;
    report << "PC Game native diagnostics: JNI loaded.";

    auto enumerateVersion = reinterpret_cast<PFN_vkEnumerateInstanceVersion>(
        vkGetInstanceProcAddr(VK_NULL_HANDLE, "vkEnumerateInstanceVersion"));
    uint32_t loaderVersion = VK_API_VERSION_1_0;
    if (enumerateVersion != nullptr &&
        enumerateVersion(&loaderVersion) == VK_SUCCESS) {
        report << "\nVulkan loader: available (API " << versionString(loaderVersion) << ")";
    } else {
        report << "\nVulkan loader: available (API 1.0 baseline)";
    }

    VkApplicationInfo appInfo{};
    appInfo.sType = VK_STRUCTURE_TYPE_APPLICATION_INFO;
    appInfo.pApplicationName = "PC Game";
    appInfo.applicationVersion = VK_MAKE_VERSION(0, 1, 0);
    appInfo.pEngineName = "PC Game Core";
    appInfo.engineVersion = VK_MAKE_VERSION(0, 1, 0);
    appInfo.apiVersion = VK_API_VERSION_1_0;

    VkInstanceCreateInfo createInfo{};
    createInfo.sType = VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO;
    createInfo.pApplicationInfo = &appInfo;

    VkInstance instance = VK_NULL_HANDLE;
    const VkResult createResult = vkCreateInstance(&createInfo, nullptr, &instance);
    if (createResult != VK_SUCCESS) {
        report << "\nVulkan instance: failed (VkResult " << createResult << ")";
        report << "\nGPU enumeration: unavailable.";
        return env->NewStringUTF(report.str().c_str());
    }

    uint32_t physicalCount = 0;
    VkResult result = vkEnumeratePhysicalDevices(instance, &physicalCount, nullptr);
    if (result != VK_SUCCESS || physicalCount == 0) {
        report << "\nVulkan instance: created."
               << "\nPhysical GPU: not exposed by the Vulkan driver.";
        vkDestroyInstance(instance, nullptr);
        return env->NewStringUTF(report.str().c_str());
    }

    std::vector<VkPhysicalDevice> devices(physicalCount);
    result = vkEnumeratePhysicalDevices(instance, &physicalCount, devices.data());
    if (result != VK_SUCCESS) {
        report << "\nGPU enumeration failed (VkResult " << result << ").";
        vkDestroyInstance(instance, nullptr);
        return env->NewStringUTF(report.str().c_str());
    }

    for (uint32_t index = 0; index < physicalCount; ++index) {
        VkPhysicalDeviceProperties properties{};
        vkGetPhysicalDeviceProperties(devices[index], &properties);

        uint32_t queueCount = 0;
        vkGetPhysicalDeviceQueueFamilyProperties(devices[index], &queueCount, nullptr);
        std::vector<VkQueueFamilyProperties> queues(queueCount);
        if (queueCount > 0) {
            vkGetPhysicalDeviceQueueFamilyProperties(devices[index], &queueCount, queues.data());
        }
        bool graphics = false;
        bool compute = false;
        for (const auto& queue : queues) {
            if (queue.queueCount == 0) continue;
            graphics = graphics || (queue.queueFlags & VK_QUEUE_GRAPHICS_BIT) != 0;
            compute = compute || (queue.queueFlags & VK_QUEUE_COMPUTE_BIT) != 0;
        }

        uint32_t extensionCount = 0;
        std::vector<VkExtensionProperties> extensions;
        if (vkEnumerateDeviceExtensionProperties(devices[index], nullptr,
                                                  &extensionCount, nullptr) == VK_SUCCESS &&
            extensionCount > 0) {
            extensions.resize(extensionCount);
            if (vkEnumerateDeviceExtensionProperties(devices[index], nullptr,
                                                      &extensionCount, extensions.data()) != VK_SUCCESS) {
                extensions.clear();
            }
        }

        report << "\n\nGPU " << (index + 1) << ": " << properties.deviceName
               << "\nType: " << deviceTypeString(properties.deviceType)
               << "\nVendor ID: 0x" << std::hex << properties.vendorID
               << " | Device ID: 0x" << properties.deviceID << std::dec
               << "\nVulkan API: " << versionString(properties.apiVersion)
               << "\nDriver version (raw): " << properties.driverVersion
               << "\nGraphics queue: " << (graphics ? "yes" : "no")
               << " | Compute queue: " << (compute ? "yes" : "no")
               << "\nVK_KHR_swapchain: "
               << (hasExtension(extensions, "VK_KHR_swapchain") ? "yes" : "no")
               << " | Device extensions: " << extensions.size();
    }

    report << "\n\nStatus: diagnostics only. No Windows game runtime or translation layer is installed.";
    vkDestroyInstance(instance, nullptr);
    return env->NewStringUTF(report.str().c_str());
}
