#include <jni.h>

extern "C"
JNIEXPORT jstring JNICALL
Java_com_pcgame_launcher_NativeBridge_engineStatus(JNIEnv* env, jobject /* thiz */) {
    constexpr const char* status =
        "PC Game Core: native JNI bridge loaded successfully. "
        "CPU translation, Wine, graphics translation, and runtime management "
        "are not integrated in this scaffold.";
    return env->NewStringUTF(status);
}
