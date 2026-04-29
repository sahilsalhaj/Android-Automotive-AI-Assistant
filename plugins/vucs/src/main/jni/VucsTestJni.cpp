/*
 * Copyright (c) 2021 LG Electronics Inc.
 * SPDX-License-Identifier: LicenseRef-LGE-Proprietary
 */

#define LOG_TAG "VucsTestJni"
#include <log/log.h>

#include <jni.h>

#include <vucs/core/VucServerApi.h>

using ::vucs::core::VucsBuffer;
using ::vucs::core::VucServerApi;
using ::vucs::core::message_id_t;
using ::vucs::core::MessageManagerApi;
using ::vucs::core::MessageManagerCallback;
using ::vucs::core::StatusCode;

static JavaVM* sJavaVM { nullptr };

extern "C"
JNIEXPORT jint
JNI_OnLoad(JavaVM* vm, void* /*reserved*/) {
    sJavaVM = vm;
    return JNI_VERSION_1_6;
}

static JNIEnv* GetJniEnv() {
    if (sJavaVM == nullptr) {
        ALOGE("%s: sJavaVM is nullptr.", __func__);
        return nullptr;
    }

    JNIEnv *env;
    jint result = sJavaVM->AttachCurrentThread(&env, nullptr);
    if (result != JNI_OK) {
        ALOGE("%s: failed AttachCurrentThread.", __func__);
        return nullptr;
    }
    return env;
}

static MessageManagerApi* GetMessageManagerApi() {
    VucServerApi* vucServerApi = VucServerApi::getInstance();
    if (vucServerApi == nullptr) {
        ALOGE("%s: vucServerApi is nullptr.", __func__);
        return nullptr;
    }
    return vucServerApi->getMessageManagerApi();
}

static jbyteArray CloneByteArray(JNIEnv* env, const VucsBuffer& src) {
    jbyteArray dst = env->NewByteArray(src.size());
    jbyte* tmp = env->GetByteArrayElements(dst, 0);
    for (size_t i = 0; i < src.size(); i++) {
        tmp[i] = src[i];
    }
    env->SetByteArrayRegion(dst, 0, src.size(), tmp);

    return dst;
}

static VucsBuffer CloneByteArray(JNIEnv* env, const jbyteArray& src) {
    if (src == nullptr) {
        return {};
    }

    VucsBuffer dst(static_cast<size_t>(env->GetArrayLength(src)));
    jbyte* tmp = env->GetByteArrayElements(src, 0);
    for (size_t i = 0; i < dst.size(); i++) {
        dst[i] = tmp[i];
    }
    return dst;
}

class TestMessageManagerCallback : public MessageManagerCallback {
public:
    void onMessage(message_id_t id, const VucsBuffer& data) override {
        if (cls == nullptr) {
            ALOGE("%s: cls is nullptr.", __func__);
            return;
        }

        JNIEnv* env = GetJniEnv();
        if (env == nullptr) {
            ALOGE("%s: env is nullptr.", __func__);
            return;
        }

        jmethodID methodID = env->GetStaticMethodID(cls, "MessageManagerCallback_onMessage", "(I[B)V");
        env->CallStaticVoidMethod(cls, methodID, static_cast<jint>(id), CloneByteArray(env, data));
    }

public:
    jclass cls { nullptr };
};

static TestMessageManagerCallback* sTestMessageManagerCallback = new TestMessageManagerCallback();

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_alliance_car_kitchensink_vhal_vucs_VucsTestJni_MessageManager_1registerCallback(
        JNIEnv* env, jobject /*thiz*/, jint id) {
    MessageManagerApi* messageManagerApi = GetMessageManagerApi();
    if (messageManagerApi == nullptr) {
        ALOGE("%s: messageManagerApi is nullptr.", __func__);
        return false;
    }

    jclass cls = env->FindClass("com/alliance/car/kitchensink/vhal/vucs/VucsTestJni");
    sTestMessageManagerCallback->cls = (jclass) env->NewGlobalRef(cls);

    messageManagerApi->registerCallback(static_cast<message_id_t>(id), sTestMessageManagerCallback);
    return true;
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_alliance_car_kitchensink_vhal_vucs_VucsTestJni_MessageManager_1unregisterCallback(
        JNIEnv* /*env*/, jobject /*thiz*/, jint id) {
    MessageManagerApi* messageManagerApi = GetMessageManagerApi();
    if (messageManagerApi == nullptr) {
        ALOGE("%s: messageManagerApi is nullptr.", __func__);
        return false;
    }

    messageManagerApi->unregisterCallback(static_cast<message_id_t>(id), sTestMessageManagerCallback);
    return true;
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_alliance_car_kitchensink_vhal_vucs_VucsTestJni_MessageManager_1sendMessage(
        JNIEnv* env, jobject /*thiz*/, jint id, jbyteArray data) {
    MessageManagerApi* messageManagerApi = GetMessageManagerApi();
    if (messageManagerApi == nullptr) {
        ALOGE("%s: messageManagerApi is nullptr.", __func__);
        return false;
    }

    return messageManagerApi->sendMessage(static_cast<message_id_t>(id), CloneByteArray(env, data)) == StatusCode::OK;
}
