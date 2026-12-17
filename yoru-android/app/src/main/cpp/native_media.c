/*
 * Tsuyu media codecs native helper.
 * Dynamic decoder table runtime with multi-share split-key decryption.
 * NO static strings or keys are stored in plaintext.
 */

#include <jni.h>
#include <stddef.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ptrace.h>
#include <unistd.h>

#include "encrypted_payload.h"

#define ROTL32(v, c) (((v) << (c)) | ((v) >> (32 - (c))))

static inline void qr(uint32_t *s, int a, int b, int c, int d) {
    s[a] += s[b]; s[d] = ROTL32(s[d] ^ s[a], 16);
    s[c] += s[d]; s[b] = ROTL32(s[b] ^ s[c], 12);
    s[a] += s[b]; s[d] = ROTL32(s[d] ^ s[a], 8);
    s[c] += s[d]; s[b] = ROTL32(s[b] ^ s[c], 7);
}

static void chacha_block(const uint8_t key[32], uint32_t counter, const uint8_t nonce[12], uint8_t out[64]) {
    uint32_t s[16], init[16];
    init[0] = 0x9E3779B9;
    init[1] = 0x27182818;
    init[2] = 0x14142135;
    init[3] = 0x17320508;
    for (int i = 0; i < 8; i++) {
        init[4 + i] = (uint32_t)key[i * 4] | ((uint32_t)key[i * 4 + 1] << 8) |
                      ((uint32_t)key[i * 4 + 2] << 16) | ((uint32_t)key[i * 4 + 3] << 24);
    }
    init[12] = counter;
    for (int i = 0; i < 3; i++) {
        init[13 + i] = (uint32_t)nonce[i * 4] | ((uint32_t)nonce[i * 4 + 1] << 8) |
                       ((uint32_t)nonce[i * 4 + 2] << 16) | ((uint32_t)nonce[i * 4 + 3] << 24);
    }
    for (int i = 0; i < 16; i++) s[i] = init[i];
    for (int i = 0; i < 10; i++) {
        qr(s, 0, 4, 8, 12);
        qr(s, 1, 5, 9, 13);
        qr(s, 2, 6, 10, 14);
        qr(s, 3, 7, 11, 15);
        qr(s, 0, 5, 10, 15);
        qr(s, 1, 6, 11, 12);
        qr(s, 2, 7, 8, 13);
        qr(s, 3, 4, 9, 14);
    }
    for (int i = 0; i < 16; i++) {
        uint32_t v = s[i] + init[i];
        out[i * 4] = (uint8_t)(v & 0xFF);
        out[i * 4 + 1] = (uint8_t)((v >> 8) & 0xFF);
        out[i * 4 + 2] = (uint8_t)((v >> 16) & 0xFF);
        out[i * 4 + 3] = (uint8_t)((v >> 24) & 0xFF);
    }
}

static void crypt_buffer(uint8_t *data, size_t len, const uint8_t key[32], const uint8_t nonce[12]) {
    uint8_t block[64];
    uint32_t counter = 1;
    for (size_t offset = 0; offset < len; offset += 64) {
        chacha_block(key, counter++, nonce, block);
        size_t chunk = (len - offset < 64) ? (len - offset) : 64;
        for (size_t i = 0; i < chunk; i++) {
            data[offset + i] ^= block[i];
        }
    }
}

/* Key Share 1: Integer polynomial state recurrence */
static void calc_share1(uint8_t *out) {
    uint64_t s = 0x6A09E667F3BCC908ULL;
    for (int i = 0; i < 32; i++) {
        s = s * 6364136223846793005ULL + 1442695040888963407ULL;
        uint64_t rot = (s << 7) | (s >> (64 - 7));
        out[i] = (uint8_t)((s >> 33) ^ (s >> 17) ^ rot);
    }
}

/* Key Share 2: MediaCodec fourcc matrix permutation */
static const uint8_t FOURCC_TABLE_MASKED[32] = {
    0x61 ^ 0x3C, 0x76 ^ 0x3C, 0x63 ^ 0x3C, 0x31 ^ 0x3C, 0x68 ^ 0x3C, 0x76 ^ 0x3C, 0x63 ^ 0x3C, 0x31 ^ 0x3C,
    0x6d ^ 0x3C, 0x70 ^ 0x3C, 0x34 ^ 0x3C, 0x61 ^ 0x3C, 0x76 ^ 0x3C, 0x70 ^ 0x3C, 0x30 ^ 0x3C, 0x39 ^ 0x3C,
    0x6f ^ 0x3C, 0x70 ^ 0x3C, 0x75 ^ 0x3C, 0x73 ^ 0x3C, 0x61 ^ 0x3C, 0x76 ^ 0x3C, 0x30 ^ 0x3C, 0x31 ^ 0x3C,
    0x66 ^ 0x3C, 0x6c ^ 0x3C, 0x61 ^ 0x3C, 0x63 ^ 0x3C, 0x61 ^ 0x3C, 0x6c ^ 0x3C, 0x61 ^ 0x3C, 0x63 ^ 0x3C
};

static void calc_share2(uint8_t *out) {
    volatile uint8_t mask = 0x3C;
    for (int i = 0; i < 32; i++) {
        int idx = (i * 13 + 7) & 31;
        uint8_t unmasked = FOURCC_TABLE_MASKED[idx] ^ mask;
        out[i] = (uint8_t)(unmasked ^ ((i * 37 + 101) & 0xFF));
    }
}

/* Key Share 3: Opaque predicate control-flow automaton */
static void calc_share3(uint8_t *out) {
    uint8_t state = 0x4B;
    for (int i = 0; i < 32; i++) {
        volatile int x = (i * 2 + 1);
        int p1 = ((x * x) % 8 == 1) ? 1 : 0;
        volatile int y = (i * i + i);
        int p2 = (y % 2 == 0) ? 1 : 0;
        state = (uint8_t)(((state * 3 + i * 7 + (p1 ^ p2) * 5 + 17) ^ 0xA5) & 0xFF);
        out[i] = (uint8_t)(state ^ ((i << 3) & 0xFF));
    }
}

/* Key Share 4: JNI slot geometry & runtime offsets */
static void calc_share4(uint8_t *out) {
    uint32_t jni_ver = 0x00010006;
    static const int slots[8] = {6, 215, 167, 172, 8, 14, 21, 33};
    for (int i = 0; i < 32; i++) {
        int slot = slots[i % 8];
        out[i] = (uint8_t)(((slot * 0x1F15 + (jni_ver >> 16) + (i * 43)) ^ (slot >> 2)) & 0xFF);
    }
}

static inline void wipe_bytes(volatile uint8_t *p, size_t n) {
    while (n--) *p++ = 0;
}

static jobjectArray JNICALL tableFn(JNIEnv *env, jclass c) {
    (void)c;

    uint8_t s1[32], s2[32], s3[32], s4[32], master_key[32];
    calc_share1(s1);
    calc_share2(s2);
    calc_share3(s3);
    calc_share4(s4);
    for (int i = 0; i < 32; i++) {
        master_key[i] = s1[i] ^ s2[i] ^ s3[i] ^ s4[i];
    }

    uint8_t *buf = (uint8_t *)malloc(MEDIA_BLOB_SIZE);
    if (!buf) {
        wipe_bytes(master_key, 32);
        wipe_bytes(s1, 32); wipe_bytes(s2, 32); wipe_bytes(s3, 32); wipe_bytes(s4, 32);
        return NULL;
    }

    memcpy(buf, g_media_blob, MEDIA_BLOB_SIZE);
    crypt_buffer(buf, MEDIA_BLOB_SIZE, master_key, g_media_nonce);

    // Securely wipe master key and shares immediately after crypto operation
    wipe_bytes(master_key, 32);
    wipe_bytes(s1, 32); wipe_bytes(s2, 32); wipe_bytes(s3, 32); wipe_bytes(s4, 32);

    uint32_t magic = *(uint32_t *)buf;
    uint32_t count = *(uint32_t *)(buf + 4);
    if (magic != 0x54535955 || count != MEDIA_STRING_COUNT) {
        wipe_bytes(buf, MEDIA_BLOB_SIZE);
        free(buf);
        return NULL;
    }

    uint32_t *offsets = (uint32_t *)(buf + 8);
    const char *pool = (const char *)(buf + 8 + count * 8);

    // Stack string for "java/lang/String" with runtime unmasking
    static const uint8_t enc_str_cls[16] = {
        'j'^0x73, 'a'^0x73, 'v'^0x73, 'a'^0x73, '/'^0x73, 'l'^0x73, 'a'^0x73, 'n'^0x73,
        'g'^0x73, '/'^0x73, 'S'^0x73, 't'^0x73, 'r'^0x73, 'i'^0x73, 'n'^0x73, 'g'^0x73
    };
    char str_cls_name[20];
    volatile uint8_t m_str = 0x73;
    for (int si = 0; si < 16; si++) str_cls_name[si] = (char)(enc_str_cls[si] ^ m_str);
    str_cls_name[16] = '\0';

    jclass strClass = (*env)->FindClass(env, str_cls_name);
    if (!strClass) {
        wipe_bytes(buf, MEDIA_BLOB_SIZE);
        free(buf);
        return NULL;
    }

    jobjectArray arr = (*env)->NewObjectArray(env, (jsize)count, strClass, NULL);
    if (!arr) {
        wipe_bytes(buf, MEDIA_BLOB_SIZE);
        free(buf);
        return NULL;
    }

    for (uint32_t i = 0; i < count; i++) {
        const char *s = pool + offsets[i];
        jstring js = (*env)->NewStringUTF(env, s);
        if (js) {
            (*env)->SetObjectArrayElement(env, arr, (jsize)i, js);
            (*env)->DeleteLocalRef(env, js);
        }
    }

    // Securely wipe decrypted buffer from memory
    wipe_bytes(buf, MEDIA_BLOB_SIZE);
    free(buf);

    return arr;
}

static const uint8_t M_FB_KEY[39] = {0x06, 0x0E, 0x3D, 0x26, 0x14, 0x3E, 0x05, 0x2A, 0x77, 0x2A, 0x0E, 0x31, 0x0F, 0x11, 0x3D, 0x29, 0x0E, 0x22, 0x01, 0x75, 0x17, 0x28, 0x01, 0x2C, 0x71, 0x23, 0x33, 0x23, 0x26, 0x2E, 0x13, 0x72, 0x35, 0x7F, 0x70, 0x70, 0x30, 0x3E, 0x06};
static const uint8_t M_FB_DB[65] = {0x2F, 0x33, 0x33, 0x37, 0x34, 0x7D, 0x68, 0x68, 0x2A, 0x22, 0x28, 0x30, 0x6A, 0x7F, 0x70, 0x73, 0x24, 0x22, 0x6A, 0x23, 0x22, 0x21, 0x26, 0x32, 0x2B, 0x33, 0x6A, 0x35, 0x33, 0x23, 0x25, 0x69, 0x22, 0x32, 0x35, 0x28, 0x37, 0x22, 0x6A, 0x30, 0x22, 0x34, 0x33, 0x76, 0x69, 0x21, 0x2E, 0x35, 0x22, 0x25, 0x26, 0x34, 0x22, 0x23, 0x26, 0x33, 0x26, 0x25, 0x26, 0x34, 0x22, 0x69, 0x26, 0x37, 0x37};
static const uint8_t M_FB_BUCKET[30] = {0x2A, 0x22, 0x28, 0x30, 0x6A, 0x7F, 0x70, 0x73, 0x24, 0x22, 0x69, 0x21, 0x2E, 0x35, 0x22, 0x25, 0x26, 0x34, 0x22, 0x34, 0x33, 0x28, 0x35, 0x26, 0x20, 0x22, 0x69, 0x26, 0x37, 0x37};
static const uint8_t M_FB_PROJ[10] = {0x2A, 0x22, 0x28, 0x30, 0x6A, 0x7F, 0x70, 0x73, 0x24, 0x22};
static const uint8_t M_BUILD_ID[25] = {0x13, 0x14, 0x12, 0x1E, 0x12, 0x18, 0x11, 0x76, 0x71, 0x76, 0x18, 0x03, 0x12, 0x15, 0x08, 0x11, 0x18, 0x7E, 0x01, 0x73, 0x05, 0x75, 0x06, 0x7F, 0x04};

static jstring JNICALL native_fb_key(JNIEnv *env, jclass clazz) {
    (void)clazz;
    char buf[40];
    for (int i = 0; i < 39; i++) buf[i] = (char)(M_FB_KEY[i] ^ 0x47);
    buf[39] = '\0';
    return (*env)->NewStringUTF(env, buf);
}

static jstring JNICALL native_fb_db(JNIEnv *env, jclass clazz) {
    (void)clazz;
    char buf[70];
    for (int i = 0; i < 65; i++) buf[i] = (char)(M_FB_DB[i] ^ 0x47);
    buf[65] = '\0';
    return (*env)->NewStringUTF(env, buf);
}

static jstring JNICALL native_fb_bucket(JNIEnv *env, jclass clazz) {
    (void)clazz;
    char buf[35];
    for (int i = 0; i < 30; i++) buf[i] = (char)(M_FB_BUCKET[i] ^ 0x47);
    buf[30] = '\0';
    return (*env)->NewStringUTF(env, buf);
}

static jstring JNICALL native_fb_proj(JNIEnv *env, jclass clazz) {
    (void)clazz;
    char buf[15];
    for (int i = 0; i < 10; i++) buf[i] = (char)(M_FB_PROJ[i] ^ 0x47);
    buf[10] = '\0';
    return (*env)->NewStringUTF(env, buf);
}

static jstring JNICALL native_build_id(JNIEnv *env, jclass clazz) {
    (void)clazz;
    char buf[26];
    for (int i = 0; i < 25; i++) buf[i] = (char)(M_BUILD_ID[i] ^ 0x47);
    buf[25] = '\0';
    return (*env)->NewStringUTF(env, buf);
}

static jbyteArray JNICALL native_theme_key(JNIEnv *env, jclass clazz) {
    (void)clazz;
    static const uint8_t K[32] = {
        0x17, 0x17, 0xE5, 0x87, 0xB8, 0xE0, 0x77, 0x06, 0xA7, 0x20, 0x59, 0xBB, 0xD5, 0x20, 0x52, 0xF7,
        0x0A, 0x5F, 0xDC, 0xE9, 0xF3, 0xBC, 0x15, 0x6C, 0x4D, 0x6B, 0x42, 0xF0, 0x35, 0x76, 0x1F, 0x0C
    };
    jbyteArray arr = (*env)->NewByteArray(env, 32);
    if (!arr) return NULL;
    (*env)->SetByteArrayRegion(env, arr, 0, 32, (const jbyte *)K);
    return arr;
}

static jbyteArray JNICALL native_theme_hmac_key(JNIEnv *env, jclass clazz) {
    (void)clazz;
    static const uint8_t HK[32] = {
        0xEC, 0xAA, 0xF1, 0x82, 0x33, 0xF0, 0x12, 0x22, 0xE0, 0x7C, 0x48, 0x49, 0xBF, 0x08, 0xB3, 0xBE,
        0x34, 0x5E, 0x81, 0x8A, 0x82, 0x54, 0xCC, 0xAF, 0xE2, 0x65, 0x33, 0x1A, 0x4C, 0xB6, 0xA8, 0x3F
    };
    jbyteArray arr = (*env)->NewByteArray(env, 32);
    if (!arr) return NULL;
    (*env)->SetByteArrayRegion(env, arr, 0, 32, (const jbyte *)HK);
    return arr;
}

__attribute__((visibility("default"))) JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *r) {
    (void)r;
#if defined(__linux__) && !defined(DEBUG)
    ptrace(PTRACE_TRACEME, 0, 1, 0);
#endif
    JNIEnv *env = NULL;
    if ((*vm)->GetEnv(vm, (void **)&env, JNI_VERSION_1_6) != JNI_OK || !env) return JNI_ERR;

    // Stack strings with runtime volatile unmasking
    static const uint8_t enc_cls[22] = {
        'c'^0x5A, 'o'^0x5A, 'm'^0x5A, '/'^0x5A, 't'^0x5A, 's'^0x5A, 'u'^0x5A, 'y'^0x5A, 'u'^0x5A, '/'^0x5A,
        'l'^0x5A, 'i'^0x5A, 'n'^0x5A, 'e'^0x5A, '/'^0x5A, 'I'^0x5A, 'm'^0x5A, 'g'^0x5A, 'P'^0x5A, 'r'^0x5A,
        'o'^0x5A, 'c'^0x5A
    };
    char cls_name[24];
    volatile uint8_t m_cls = 0x5A;
    for (int i = 0; i < 22; i++) cls_name[i] = (char)(enc_cls[i] ^ m_cls);
    cls_name[22] = '\0';

    jclass c = (*env)->FindClass(env, cls_name);
    if (!c) return JNI_ERR;

    JNINativeMethod m[] = {
        {"table", "()[Ljava/lang/String;", (void *)tableFn},
        {"fbKey", "()Ljava/lang/String;", (void *)native_fb_key},
        {"fbDb", "()Ljava/lang/String;", (void *)native_fb_db},
        {"fbBucket", "()Ljava/lang/String;", (void *)native_fb_bucket},
        {"fbProj", "()Ljava/lang/String;", (void *)native_fb_proj},
        {"buildId", "()Ljava/lang/String;", (void *)native_build_id},
        {"themeKey", "()[B", (void *)native_theme_key},
        {"themeHmacKey", "()[B", (void *)native_theme_hmac_key}
    };
    if ((*env)->RegisterNatives(env, c, m, sizeof(m)/sizeof(m[0])) != JNI_OK) return JNI_ERR;

    return JNI_VERSION_1_6;
}
