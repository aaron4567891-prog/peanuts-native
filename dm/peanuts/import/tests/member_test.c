// PEANUTS: fabricated collection, member-first CNMT order. No console keys or game content.
#include "nximport.h"
#include "nsp_fixture.h"

#define REQUIRE(expr) do { if (!(expr)) { fprintf(stderr, "line %d: %s (%s)\n", __LINE__, #expr, nximport_last_error()); exit(1); } } while (0)
#define APP UINT64_C(0x010090c022978000)
enum { GOOD, WRONG_PID, WRONG_INDEX, NO_ROM, DUPLICATE, NEW_VERSION, MISSING, WRONG_MENU, NO_MAIN, NOT_PROGRAM };

static void collection(const FxKeys *keys, int variant, size_t sizes[2]) {
    FxEnt entries[3] = {0}; FxBuf blobs[3] = {0}, nsp = {0};
    uint8_t cnmt[0x30 + 3 * 0x38] = {0};
    fx_w64(cnmt, APP); fx_w32(cnmt + 8, variant == NEW_VERSION); cnmt[12] = 0x80;
    fx_w16(cnmt + 14, 0x10); fx_w16(cnmt + 16, variant == DUPLICATE ? 3 : 2);
    for (int i = 0; i < 2; i++) {
        FxNca n = {0}; uint8_t build[32];
        n.title_id = APP + (i ? (variant == WRONG_MENU) : (variant == WRONG_PID ? 2 : 3));
        n.content_type = !i && variant == NOT_PROGRAM ? 4 : 0;
        fx_exefs(&n.sec[0], build); if (!i && variant == NO_MAIN) n.sec[0].present = 0;
        FxFile file = { .path = "marker", .size = 1, .data = (const uint8_t *)(i ? "A" : "B") };
        n.sec[1].present = i || variant != NO_ROM; n.sec[1].crypt = 3; fx_romfs(&file, 1, &n.sec[1].body);
        fx_nca(keys, &n, &blobs[i]); free(n.sec[0].body.p); free(n.sec[1].body.p);
        uint8_t *r = cnmt + 0x30 + 0x38 * i; r[0x20] = (uint8_t)(1 + i);
        sizes[i] = blobs[i].n; fx_w64(r + 0x30, blobs[i].n);
        r[0x36] = 1; r[0x37] = i ? 0 : variant == WRONG_INDEX ? 2 : 3;
        fx_hex(entries[i].name, r + 0x20, 16); strcat(entries[i].name, ".nca");
        entries[i].p = blobs[i].p; entries[i].n = blobs[i].n;
    }
    memcpy(cnmt + 0x30 + 2 * 0x38, cnmt + 0x30, 0x38);
    FxEnt meta_file = { "Application.cnmt", cnmt, sizeof cnmt - (variant == DUPLICATE ? 0 : 0x38) };
    FxNca meta = { .content_type = 1, .title_id = APP }; meta.sec[0].present = 1; meta.sec[0].fs_type = NX_FS_PFS0; meta.sec[0].crypt = 3;
    fx_fs0(&meta_file, 1, 0, &meta.sec[0].body); fx_nca(keys, &meta, &blobs[2]); free(meta.sec[0].body.p);
    strcpy(entries[2].name, "collection.cnmt.nca"); entries[2].p = blobs[2].p; entries[2].n = blobs[2].n;
    int skip = variant == MISSING; fx_fs0(entries + skip, 3 - skip, 0, &nsp); fx_write("collection.nsp", nsp.p, nsp.n);
    free(nsp.p); for (int i = 0; i < 3; i++) free(blobs[i].p);
}

static void marker(const char *path, int expected) {
    REQUIRE(!nximport_nup_extract("selected.nup", path, "marker.bin"));
    FILE *f = fopen("marker.bin", "rb"); REQUIRE(f && fgetc(f) == expected && fgetc(f) == EOF); fclose(f);
}

static void progress(void *user, const char *step, long long done, long long total) {
    if (!strcmp(step, "base/program") && done > 0 && done <= total) *(int *)user = 1;
}

int main(void) {
    FxKeys keys; fx_keys_make(&keys, "fabricated.keys"); REQUIRE(!nximport_keys("fabricated.keys"));
    const char *in[] = { "collection.nsp", "collection.nsp" }, *root = "010090c022978000", *member = "010090c022978003";
    for (int v = GOOD; v <= NOT_PROGRAM; v++) {
        NxImportInfo rows[2]; int n; size_t sizes[2]; collection(&keys, v, sizes);
        REQUIRE(!nximport_probe(in[0], rows, 2, &n)); REQUIRE(n == (v == GOOD ? 2 : 1)); REQUIRE(!strcmp(rows[0].title_id, root));
        REQUIRE(!rows[0].program_index);
        if (v != GOOD) { REQUIRE(nximport_write_nup("selected.nup", in, 1, member, NULL, NULL)); continue; }
        REQUIRE(!strcmp(rows[1].title_id, member) && !strcmp(rows[1].app_id, member) && !rows[1].kind && !rows[1].version);
        REQUIRE(rows[1].program_index == 3);
        REQUIRE(rows[0].size == sizes[1] && rows[1].size == sizes[0] + sizes[1] && !rows[1].unpack && !rows[1].check);
        REQUIRE(!nximport_write_nup("selected.nup", in, 1, root, NULL, NULL)); marker("base/romfs/marker", 'A');
        REQUIRE(nximport_nup_extract("selected.nup", "base/program/3/romfs/marker", "marker.bin"));
        REQUIRE(nximport_write_nup("selected.nup", in, 2, member, NULL, NULL));
        FxNca patch = {0}; fx_title(&keys, "patch.nsp", APP + 0x800, APP, 1, 1, &patch, 0, 0, 0);
        in[1] = "patch.nsp"; REQUIRE(nximport_write_nup("selected.nup", in, 2, member, NULL, NULL)); remove("patch.nsp");
        int saw_member = 0; REQUIRE(!nximport_write_nup("selected.nup", in, 1, member, progress, &saw_member)); REQUIRE(saw_member);
        marker("base/romfs/marker", 'A'); marker("base/program/3/romfs/marker", 'B');
        // Verify the actual package table, not just names emitted by the listing API.
        uint8_t header[0x80 + 0x30 + 0x40]; FILE *f = fopen("selected.nup", "rb");
        REQUIRE(f && fread(header, 1, sizeof header, f) == sizeof header); fclose(f);
        uint32_t count; uint64_t tid; memcpy(&count, header + 0x84, 4); memcpy(&tid, header + 0xb0, 8);
        REQUIRE(count == 1 && tid == APP && header[0xb0 + 0x18] == 0);
        REQUIRE(!nximport_nup_extract("selected.nup", "base/program/3/exefs/main", "marker.bin"));
    }
    remove("collection.nsp"); remove("selected.nup"); remove("fabricated.keys"); remove("marker.bin"); return 0;
}
