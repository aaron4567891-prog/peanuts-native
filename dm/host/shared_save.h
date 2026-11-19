#ifndef DM_SHARED_SAVE_H
#define DM_SHARED_SAVE_H
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <stdio.h>
static inline int dm_shared_save(void) { const char *s = getenv("DM_DUET_SHARED_SAVE"); return s && !strcmp(s, "1"); }
static inline int dm_shared_uid(const void *uid) {
    const char *s = getenv("DM_DUET_ACCOUNT_UID");
    if (!uid || !s || strlen(s) != 32) return 0;
    uint64_t words[2]; memcpy(words, uid, sizeof words);
    char expected[33]; snprintf(expected, sizeof expected, "%016llx%016llx", (unsigned long long)words[0], (unsigned long long)words[1]);
    return (words[0] | words[1]) && !strcmp(expected, s);
}
static inline int dm_shared_path(const char *key, char *out, size_t cap) {
    const char *s = getenv(key);
    if (cap) out[0] = 0;
    if (!s || s[0] != '/' || strlen(s) >= cap) return -1;
    memcpy(out, s, strlen(s) + 1); return 1;
}
static inline int dm_shared_account_dir(const void *uid, char *out, size_t cap) {
    if (cap) out[0] = 0;
    return dm_shared_uid(uid) ? dm_shared_path("DM_DUET_ACCOUNT_SAVE", out, cap) : -1;
}
static inline int dm_shared_device_dir(char *out, size_t cap) { return dm_shared_path("DM_DUET_DEVICE_SAVE", out, cap); }
#endif
