// PEANUTS: the offline translator currently emits triangle domain, equal spacing and guest CCW for every TES.
// Only TES keys whose guest mode was verified against their Vulkan chain may run. pack_android.py ships game.tsv verbatim.
#pragma once
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static inline size_t vka_tess_keys(FILE *f, const char *chain, uint64_t *out, size_t cap) {
    char line[128], prefix[64];
    int n = snprintf(prefix, sizeof prefix, "vk_tess_triangles\t%s\t", chain);
    if (n < 0 || n >= (int)sizeof prefix) return 0;
    size_t used = 0;
    while (fgets(line, sizeof line, f)) {
        if (!strchr(line, '\n') && !feof(f)) { int c; while ((c = fgetc(f)) != '\n' && c != EOF) {} continue; }
        if (strncmp(line, prefix, (size_t)n)) continue;
        char *key = line + n;
        if (strspn(key, "0123456789abcdef") != 16 || (strcmp(key + 16, "\n") && strcmp(key + 16, "\r\n") && key[16])) continue;
        if (used == cap) return 0;   // Refuse an oversized list instead of silently truncating the evidence.
        out[used++] = strtoull(key, NULL, 16);
    }
    return ferror(f) ? 0 : used;
}
