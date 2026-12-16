/*
 * mpv-android JNI 桥模板（复刻文档 6.1）。
 *
 * 本文件按逆向所得的 32 个 Java_is_xyz_mpv_MPVLib_* 入口逐一实现骨架，
 * 实际链接 libmpv 需要 NDK + libmpv 预编译产物，见 REPLICA-SPEC.md 第 19 节
 * 的许可证确认前置条件。当前仓库未配置 nativeBuild，不会编译本文件。
 */
#include <jni.h>
#include <android/log.h>
#include <pthread.h>
#include <string.h>
#include <stdlib.h>

#define LOG_TAG "MPVLib-nativelog"
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

/* libmpv 的 C API 前瞻声明：集成时替换为 <mpv/client.h> */
typedef struct mpv_handle mpv_handle;
typedef struct mpv_event {
    int event_id;
    void *reply_userdata;
    int error;
    void *data;
} mpv_event;

static JavaVM *g_vm = NULL;
static pthread_key_t g_thread_key;

static void detach_thread(void *value) {
    if (value != NULL) {
        JNIEnv *env = (JNIEnv *) value;
        (*g_vm)->DetachCurrentThread(g_vm);
        (void) env;
    }
}

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void) reserved;
    g_vm = vm;
    if (pthread_key_create(&g_thread_key, detach_thread) != 0) {
        return JNI_ERR;
    }
    return JNI_VERSION_1_6;
}

static JNIEnv *attach_current_thread(void) {
    JNIEnv *env = NULL;
    if ((*g_vm)->GetEnv(g_vm, (void **) &env, JNI_VERSION_1_6) == JNI_OK) {
        return env;
    }
    if ((*g_vm)->AttachCurrentThread(g_vm, &env, NULL) != JNI_OK) {
        return NULL;
    }
    pthread_setspecific(g_thread_key, env);
    return env;
}

/* ---------------------------------------------------------------- 生命周期 */
JNIEXPORT void JNICALL
Java_com_replica_core_mpv_MPVLib_create(JNIEnv *env, jclass clazz, jobject context) {
    (void) env; (void) clazz; (void) context;
    LOGD("create");
}

JNIEXPORT void JNICALL
Java_com_replica_core_mpv_MPVLib_init(JNIEnv *env, jclass clazz) {
    (void) env; (void) clazz;
    LOGD("init");
}

JNIEXPORT void JNICALL
Java_com_replica_core_mpv_MPVLib_destroy(JNIEnv *env, jclass clazz) {
    (void) env; (void) clazz;
    LOGD("destroy");
}

JNIEXPORT jint JNICALL
Java_com_replica_core_mpv_MPVLib_destroyNative(JNIEnv *env, jclass clazz) {
    (void) env; (void) clazz;
    return 0;
}

/* ---------------------------------------------------------------- Surface */
JNIEXPORT void JNICALL
Java_com_replica_core_mpv_MPVLib_attachSurface(JNIEnv *env, jclass clazz, jobject surface) {
    (void) env; (void) clazz; (void) surface;
}

JNIEXPORT void JNICALL
Java_com_replica_core_mpv_MPVLib_detachSurface(JNIEnv *env, jclass clazz) {
    (void) env; (void) clazz;
}

JNIEXPORT void JNICALL
Java_com_replica_core_mpv_MPVLib_replaceSurface(JNIEnv *env, jclass clazz, jobject surface) {
    (void) env; (void) clazz; (void) surface;
}

JNIEXPORT void JNICALL
Java_com_replica_core_mpv_MPVLib_attachOsdSurface(JNIEnv *env, jclass clazz, jobject surface) {
    (void) env; (void) clazz; (void) surface;
}

JNIEXPORT void JNICALL
Java_com_replica_core_mpv_MPVLib_detachOsdSurface(JNIEnv *env, jclass clazz) {
    (void) env; (void) clazz;
}

JNIEXPORT void JNICALL
Java_com_replica_core_mpv_MPVLib_replaceOsdSurface(JNIEnv *env, jclass clazz, jobject surface) {
    (void) env; (void) clazz; (void) surface;
}

/* ---------------------------------------------------------------- 命令/属性 */
JNIEXPORT void JNICALL
Java_com_replica_core_mpv_MPVLib_command(JNIEnv *env, jclass clazz, jobjectArray args) {
    (void) env; (void) clazz; (void) args;
}

JNIEXPORT jobject JNICALL
Java_com_replica_core_mpv_MPVLib_commandNode(JNIEnv *env, jclass clazz, jobjectArray args) {
    (void) env; (void) clazz; (void) args;
    return NULL;
}

JNIEXPORT jint JNICALL
Java_com_replica_core_mpv_MPVLib_commandResult(JNIEnv *env, jclass clazz, jobjectArray args) {
    (void) env; (void) clazz; (void) args;
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_replica_core_mpv_MPVLib_enqueueCommand(JNIEnv *env, jclass clazz, jlong reply_id, jobjectArray args) {
    (void) env; (void) clazz; (void) reply_id; (void) args;
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_replica_core_mpv_MPVLib_enqueueCommandLongResult(JNIEnv *env, jclass clazz, jlong reply_id, jstring key, jobjectArray args) {
    (void) env; (void) clazz; (void) reply_id; (void) key; (void) args;
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_replica_core_mpv_MPVLib_setOptionString(JNIEnv *env, jclass clazz, jstring key, jstring value) {
    (void) env; (void) clazz; (void) key; (void) value;
    return 0;
}

JNIEXPORT jstring JNICALL
Java_com_replica_core_mpv_MPVLib_getPropertyString(JNIEnv *env, jclass clazz, jstring key) {
    (void) env; (void) clazz; (void) key;
    return NULL;
}

JNIEXPORT jobject JNICALL
Java_com_replica_core_mpv_MPVLib_getPropertyInt(JNIEnv *env, jclass clazz, jstring key) {
    (void) env; (void) clazz; (void) key;
    return NULL;
}

JNIEXPORT jobject JNICALL
Java_com_replica_core_mpv_MPVLib_getPropertyDouble(JNIEnv *env, jclass clazz, jstring key) {
    (void) env; (void) clazz; (void) key;
    return NULL;
}

JNIEXPORT jobject JNICALL
Java_com_replica_core_mpv_MPVLib_getPropertyBoolean(JNIEnv *env, jclass clazz, jstring key) {
    (void) env; (void) clazz; (void) key;
    return NULL;
}

JNIEXPORT jbyteArray JNICALL
Java_com_replica_core_mpv_MPVLib_getPropertyByteArray(JNIEnv *env, jclass clazz, jstring key) {
    (void) env; (void) clazz; (void) key;
    return NULL;
}

JNIEXPORT jobject JNICALL
Java_com_replica_core_mpv_MPVLib_getPropertyNode(JNIEnv *env, jclass clazz, jstring key) {
    (void) env; (void) clazz; (void) key;
    return NULL;
}

JNIEXPORT void JNICALL
Java_com_replica_core_mpv_MPVLib_setPropertyString(JNIEnv *env, jclass clazz, jstring key, jstring value) {
    (void) env; (void) clazz; (void) key; (void) value;
}

JNIEXPORT jint JNICALL
Java_com_replica_core_mpv_MPVLib_setPropertyInt(JNIEnv *env, jclass clazz, jstring key, jint value) {
    (void) env; (void) clazz; (void) key; (void) value;
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_replica_core_mpv_MPVLib_setPropertyDouble(JNIEnv *env, jclass clazz, jstring key, jdouble value) {
    (void) env; (void) clazz; (void) key; (void) value;
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_replica_core_mpv_MPVLib_setPropertyBoolean(JNIEnv *env, jclass clazz, jstring key, jboolean value) {
    (void) env; (void) clazz; (void) key; (void) value;
    return 0;
}

JNIEXPORT void JNICALL
Java_com_replica_core_mpv_MPVLib_setPropertyNode(JNIEnv *env, jclass clazz, jstring key, jobject value) {
    (void) env; (void) clazz; (void) key; (void) value;
}

JNIEXPORT jint JNICALL
Java_com_replica_core_mpv_MPVLib_observeProperty(JNIEnv *env, jclass clazz, jstring key, jint format) {
    (void) env; (void) clazz; (void) key; (void) format;
    return 0;
}

/* ---------------------------------------------------------------- 缩略图 */
JNIEXPORT jobject JNICALL
Java_com_replica_core_mpv_MPVLib_grabThumbnail(JNIEnv *env, jclass clazz, jint format) {
    (void) env; (void) clazz; (void) format;
    return NULL;
}

JNIEXPORT jobject JNICALL
Java_com_replica_core_mpv_MPVLib_grabThumbnailFast(JNIEnv *env, jclass clazz, jstring path, jdouble position, jint width, jboolean fast) {
    (void) env; (void) clazz; (void) path; (void) position; (void) width; (void) fast;
    return NULL;
}

JNIEXPORT void JNICALL
Java_com_replica_core_mpv_MPVLib_setThumbnailJavaVM(JNIEnv *env, jclass clazz, jobject context) {
    (void) env; (void) clazz; (void) context;
}

JNIEXPORT void JNICALL
Java_com_replica_core_mpv_MPVLib_clearThumbnailCache(JNIEnv *env, jclass clazz) {
    (void) env; (void) clazz;
}

/* ---------------------------------------------------------------- native -> Java 回调 */
static void emit_event(jint event_id, jobject node) {
    JNIEnv *env = attach_current_thread();
    if (env == NULL) return;
    jclass clazz = (*env)->FindClass(env, "com/replica/core/mpv/MPVLib");
    if (clazz == NULL) return;
    jmethodID method = (*env)->GetStaticMethodID(env, clazz, "event", "(ILcom/replica/core/mpv/MPVNode;)V");
    if (method == NULL) return;
    (*env)->CallStaticVoidMethod(env, clazz, method, event_id, node);
    (void) attach_current_thread;
}

static void emit_property(const char *name, const char *value) {
    JNIEnv *env = attach_current_thread();
    if (env == NULL) return;
    jclass clazz = (*env)->FindClass(env, "com/replica/core/mpv/MPVLib");
    if (clazz == NULL) return;
    jmethodID method = (*env)->GetStaticMethodID(env, clazz, "eventProperty", "(Ljava/lang/String;Ljava/lang/String;)V");
    if (method == NULL) return;
    jstring jname = (*env)->NewStringUTF(env, name);
    jstring jvalue = (*env)->NewStringUTF(env, value);
    (*env)->CallStaticVoidMethod(env, clazz, method, jname, jvalue);
    (*env)->DeleteLocalRef(env, jname);
    (*env)->DeleteLocalRef(env, jvalue);
}

static void emit_end_file(jint reason, jint error, const char *message) {
    JNIEnv *env = attach_current_thread();
    if (env == NULL) return;
    jclass clazz = (*env)->FindClass(env, "com/replica/core/mpv/MPVLib");
    if (clazz == NULL) return;
    jmethodID method = (*env)->GetStaticMethodID(env, clazz, "eventEndFile", "(IILjava/lang/String;)V");
    if (method == NULL) return;
    jstring jmessage = (*env)->NewStringUTF(env, message ? message : "");
    (*env)->CallStaticVoidMethod(env, clazz, method, reason, error, jmessage);
    (*env)->DeleteLocalRef(env, jmessage);
}

/* 供未来 mpv 事件线程调用 */
void replica_mpv_emit_all(int event_id, void *data) {
    (void) event_id; (void) data;
    emit_event(0, NULL);
    emit_property("", "");
    emit_end_file(0, 0, "");
}
