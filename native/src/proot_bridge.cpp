#include <jni.h>

#include <dlfcn.h>
#include <fcntl.h>
#include <sys/stat.h>
#include <unistd.h>

#include <cstdio>
#include <cstdlib>
#include <string>
#include <vector>

namespace {
std::string fromJavaString(JNIEnv* env, jstring value) {
    if (value == nullptr) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}
}  // namespace

extern "C"
JNIEXPORT jint JNICALL
Java_com_pcgame_launcher_NativeBridge_runProot(
    JNIEnv* env, jobject /* thiz */, jobjectArray arguments,
    jstring logPathValue, jstring hostTmpValue, jstring libraryPathValue) {
    const std::string logPath = fromJavaString(env, logPathValue);
    const std::string hostTmp = fromJavaString(env, hostTmpValue);
    const std::string libraryPath = fromJavaString(env, libraryPathValue);

    if (logPath.empty() || hostTmp.empty() || libraryPath.empty() || arguments == nullptr) {
        return -2;
    }

    mkdir(hostTmp.c_str(), 0700);
    setenv("TMPDIR", hostTmp.c_str(), 1);

    const int logFd = open(logPath.c_str(), O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0600);
    if (logFd < 0) return -3;

    // Prefer the extracted path; fall back to Android's app linker namespace,
    // which can resolve a library loaded from the APK by System.loadLibrary.
    void* handle = nullptr;
    if (!libraryPath.empty()) {
        handle = dlopen(libraryPath.c_str(), RTLD_NOW | RTLD_LOCAL);
    }
    if (handle == nullptr) {
        dlerror();
        handle = dlopen("libproot.so", RTLD_NOW | RTLD_LOCAL);
    }
    if (handle == nullptr) {
        const char* error = dlerror();
        dprintf(logFd, "PRoot library load failed (path=%s): %s\\n",
                libraryPath.c_str(), error == nullptr ? "unknown" : error);
        close(logFd);
        return -4;
    }

    using ProotMain = int (*)(int, char* const*);
    auto entry = reinterpret_cast<ProotMain>(dlsym(handle, "proot_main"));
    if (entry == nullptr) {
        const char* error = dlerror();
        dprintf(logFd, "PRoot entry point missing: %s\n", error == nullptr ? "unknown" : error);
        close(logFd);
        return -5;
    }

    const jsize count = env->GetArrayLength(arguments);
    std::vector<std::string> values;
    values.reserve(static_cast<size_t>(count) + 1);
    values.emplace_back("proot");
    for (jsize i = 0; i < count; ++i) {
        auto item = static_cast<jstring>(env->GetObjectArrayElement(arguments, i));
        values.push_back(fromJavaString(env, item));
        env->DeleteLocalRef(item);
    }

    std::vector<char*> argv;
    argv.reserve(values.size() + 1);
    for (auto& value : values) argv.push_back(value.data());
    argv.push_back(nullptr);

    const int savedOut = dup(STDOUT_FILENO);
    const int savedErr = dup(STDERR_FILENO);
    if (dup2(logFd, STDOUT_FILENO) < 0 || dup2(logFd, STDERR_FILENO) < 0) {
        if (savedOut >= 0) { dup2(savedOut, STDOUT_FILENO); close(savedOut); }
        if (savedErr >= 0) { dup2(savedErr, STDERR_FILENO); close(savedErr); }
        close(logFd);
        return -6;
    }
    close(logFd);

    // Upstream PRoot's CLI may call exit() after its trace loop. The caller
    // therefore runs this JNI method only in the dedicated :proot service process.
    const int result = entry(static_cast<int>(values.size()), argv.data());

    fflush(stdout);
    fflush(stderr);
    if (savedOut >= 0) { dup2(savedOut, STDOUT_FILENO); close(savedOut); }
    if (savedErr >= 0) { dup2(savedErr, STDERR_FILENO); close(savedErr); }
    dlclose(handle);
    return result;
}
