#include <jni.h>
#include <stddef.h>

/*
 * Self-built JNI bridge for Conscrypt's exporter. Java reflection is hidden-API
 * filtered on Android 11; a JNI call to the boot class method is not.
 */
JNIEXPORT jbyteArray JNICALL
Java_com_p780_wirelessprobe_NativeBridge_exportKeyingMaterial(
    JNIEnv *env, jclass self, jobject socket, jstring label,
    jbyteArray context, jint length)
{
    (void)self;
    jclass conscrypt = (*env)->FindClass(env, "com/android/org/conscrypt/Conscrypt");
    if (conscrypt == NULL) return NULL;
    jmethodID mid = (*env)->GetStaticMethodID(
        env, conscrypt, "exportKeyingMaterial",
        "(Ljavax/net/ssl/SSLSocket;Ljava/lang/String;[BI)[B");
    if (mid == NULL) return NULL;
    return (jbyteArray)(*env)->CallStaticObjectMethod(
        env, conscrypt, mid, socket, label, context, length);
}
