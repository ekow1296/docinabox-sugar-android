// DocInABox Sugar: stand-in for Juggluco's LibreView client (Common/src/main/cpp/net/libreview/),
// which is not compiled into Sugar (CMakeLists.txt, DOCINABOX). Sugar never sends readings to
// Abbott: these keep the JNI entry points and functions the rest of Juggluco calls, doing nothing.
#include <jni.h>
#include "fromjava.h"

extern "C" JNIEXPORT void JNICALL fromjava(clearlibreFromMSec)(JNIEnv *, jclass, jlong) {}
extern "C" JNIEXPORT void JNICALL fromjava(wakelibreview)(JNIEnv *, jclass, int) {}
extern "C" JNIEXPORT jboolean JNICALL fromjava(getuselibreview)(JNIEnv *, jclass) { return JNI_FALSE; }
extern "C" JNIEXPORT void JNICALL fromjava(setuselibreview)(JNIEnv *, jclass, jboolean) {}
extern "C" JNIEXPORT void JNICALL fromjava(askServerforAccountID)(JNIEnv *, jclass) {}
extern "C" JNIEXPORT void JNICALL fromjava(saveDevice)(JNIEnv *, jclass, jstring, jstring, jstring, int) {}
extern "C" JNIEXPORT void JNICALL fromjava(libreReceiverInit)(JNIEnv *, jclass, jstring, jbyteArray, jbyteArray) {}
extern "C" JNIEXPORT jbyteArray JNICALL fromjava(libreReceiverCrypt)(JNIEnv *, jclass, jint, jbyteArray, jbyteArray) { return nullptr; }

// Called by Juggluco to start or wake the LibreView upload thread, which Sugar does not have.
void initlibreviewjni(JNIEnv *) {}
void startlibrethread() {}
void setAskForAccount() {}
void wakeaftermin(const int) {}
void wakelibrecurrent() {}
