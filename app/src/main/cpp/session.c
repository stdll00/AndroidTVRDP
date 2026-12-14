#include <jni.h>
#include <string.h>
#include <freerdp/autodetect.h>
#include <freerdp/client/rdpgfx.h>
#include <freerdp/gdi/gdi.h>
#include <freerdp/settings.h>
#include "session_options.h"
#include "android_jni_callback.h"

#ifndef WITH_LIBSMB2
#error "The TV client requires FreeRDP with Windows session shadow support"
#endif

// Fail closed before authentication if command-line parsing changed the intended
// session, access level or consent policy. Never fall back to a regular logon.
JNIEXPORT jboolean JNICALL
Java_com_freerdp_freerdpcore_services_LibFreeRDP_checkSessionMode(
    JNIEnv* env, jclass bridge, jlong handle, jlong shadowSession, jboolean control)
{
    const freerdp* instance = (const freerdp*)handle;
    const rdpSettings* settings = instance->context->settings;
    if (!freerdp_settings_get_bool(settings, FreeRDP_RemoteShadowMode))
        return (shadowSession == 0 && !control) ? JNI_TRUE : JNI_FALSE;

    return (shadowSession > 0 &&
            shadowSession == freerdp_settings_get_uint32(settings, FreeRDP_RemoteShadowSessionId) &&
            !!control == !!freerdp_settings_get_bool(settings, FreeRDP_RemoteShadowControl) &&
            !freerdp_settings_get_bool(settings, FreeRDP_RemoteShadowNoConsentPrompt) &&
            !freerdp_settings_get_bool(settings, FreeRDP_RemoteAssistanceRequestControl) &&
            freerdp_settings_get_bool(settings, FreeRDP_NlaSecurity)) ? JNI_TRUE : JNI_FALSE;
}

static JavaVM* java_vm;
static jclass bridge_class;
static jmethodID verify_method;

static int verify_certificate(freerdp* instance, const BYTE* pem, size_t length,
                              const char* host, UINT16 port, DWORD flags)
{
    JNIEnv* env = nullptr;
    const jint state = (*java_vm)->GetEnv(java_vm, (void**)&env, JNI_VERSION_1_6);
    if (state == JNI_EDETACHED &&
        (*java_vm)->AttachCurrentThread(java_vm, &env, nullptr) != JNI_OK)
        return -1;
    if (!env)
        return -1;

    int result = -1;
    if (length > 0 && length <= 65536 && (*env)->PushLocalFrame(env, 4) == JNI_OK)
    {
        jbyteArray bytes = (*env)->NewByteArray(env, (jsize)length);
        jstring name = (*env)->NewStringUTF(env, host);
        if (bytes && name)
        {
            (*env)->SetByteArrayRegion(env, bytes, 0, (jsize)length, (const jbyte*)pem);
            result = (*env)->CallStaticBooleanMethod(env, bridge_class, verify_method,
                (jlong)instance, bytes, name, (jint)port, (jint)flags) ? 1 : -1;
        }
        (*env)->PopLocalFrame(env, nullptr);
    }
    if ((*env)->ExceptionCheck(env))
    {
        (*env)->ExceptionClear(env);
        result = -1;
    }
    if (state == JNI_EDETACHED)
        (*java_vm)->DetachCurrentThread(java_vm);
    return result;
}

static BOOL report_network_rtt(rdpAutoDetect* autodetect, RDP_TRANSPORT_TYPE transport,
                               UINT16 sequence, const rdpNetworkCharacteristicsResult* result)
{
    freerdp_callback("OnNetworkRtt", "(JJ)V", (jlong)autodetect->context->instance,
                     (jlong)result->averageRTT);
    return TRUE;
}

JNIEXPORT void JNICALL
Java_com_freerdp_freerdpcore_services_LibFreeRDP_observeNetworkRtt(
    JNIEnv* env, jclass bridge, jlong handle)
{
    freerdp* instance = (freerdp*)handle;
    rdpAutoDetect* autodetect = autodetect_get(instance->context);
    // The pinned Android client leaves this observer unset. Preserve an existing handler.
    if (autodetect && !autodetect->NetworkCharacteristicsResult)
        autodetect->NetworkCharacteristicsResult = report_network_rtt;
}

JNIEXPORT jboolean JNICALL
Java_com_freerdp_freerdpcore_services_LibFreeRDP_requireCertificate(
    JNIEnv* env, jclass bridge, jlong handle)
{
    freerdp* instance = (freerdp*)handle;
    if (!instance || !instance->context)
        return JNI_FALSE;
    if (!bridge_class)
    {
        if ((*env)->GetJavaVM(env, &java_vm) != JNI_OK)
            return JNI_FALSE;
        verify_method = (*env)->GetStaticMethodID(env, bridge, "verifyCertificate", "(J[BLjava/lang/String;II)Z");
        if (!verify_method)
            return JNI_FALSE;
        bridge_class = (*env)->NewGlobalRef(env, bridge);
        if (!bridge_class)
            return JNI_FALSE;
    }
    instance->VerifyX509Certificate = verify_certificate;
    return freerdp_settings_set_bool(instance->context->settings,
                                     FreeRDP_ExternalCertificateManagement, TRUE) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_freerdp_freerdpcore_services_LibFreeRDP_setInputPriority(
    JNIEnv* env, jclass bridge, jlong handle, jboolean enabled)
{
    const freerdp* instance = (const freerdp*)handle;
    TvRdpAndroidContext* context = (TvRdpAndroidContext*)instance->context;
    context->inputFirst = (enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_freerdp_freerdpcore_services_LibFreeRDP_join(
    JNIEnv* env, jclass bridge, jlong handle)
{
    freerdp* instance = (freerdp*)handle;
    androidContext* context = (androidContext*)instance->context;
    if (context->thread)
    {
        WaitForSingleObject(context->thread, INFINITE);
        CloseHandle(context->thread);
        context->thread = nullptr;
    }
}

// Called from the graphics callback on the FreeRDP worker while the GDI context is live.
JNIEXPORT jstring JNICALL
Java_com_freerdp_freerdpcore_services_LibFreeRDP_avc420Decoder(
    JNIEnv* env, jclass bridge, jlong handle)
{
    const freerdp* instance = (freerdp*)handle;
    const rdpGdi* gdi = instance->context->gdi;
    if (!gdi || !gdi->gfx)
        return nullptr;

    const char* backend = rdpgfx_stats_decoder_backend(gdi->gfx, RDPGFX_CODECID_AVC420);
    if (!backend)
        return nullptr;

    for (size_t i = 0; i < rdpgfx_stats_max_index(); i++)
    {
        if (strcmp(rdpgfx_stats_name_for_index(i), "RDPGFX_CODECID_AVC420_PICTURES") == 0)
            return rdpgfx_stats_value_for_index(gdi->gfx, i) > 0
                       ? (*env)->NewStringUTF(env, backend) : nullptr;
    }
    return nullptr;
}
