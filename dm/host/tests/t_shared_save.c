// cc -std=c11 -D_POSIX_C_SOURCE=200809L -Wall -Wextra -Werror dm/host/tests/t_shared_save.c -o /tmp/t_shared_save && /tmp/t_shared_save
#include "../shared_save.h"
#include <assert.h>
int main(void) {
    uint64_t selected[2] = {0x0123456789abcdefULL, 0xfedcba9876543210ULL}, other[2] = {1, 2};
    char out[128];
    assert(!dm_shared_save());
    setenv("DM_DUET_SHARED_SAVE", "1", 1);
    setenv("DM_DUET_ACCOUNT_UID", "0123456789abcdeffedcba9876543210", 1);
    setenv("DM_DUET_ACCOUNT_SAVE", "/canonical/account/title", 1);
    setenv("DM_DUET_DEVICE_SAVE", "/canonical/device/title", 1);
    assert(dm_shared_account_dir(selected, out, sizeof out) == 1 && !strcmp(out, "/canonical/account/title"));
    assert(dm_shared_account_dir(other, out, sizeof out) == -1 && !out[0]);
    assert(dm_shared_account_dir(NULL, out, sizeof out) == -1);
    assert(dm_shared_device_dir(out, sizeof out) == 1 && !strcmp(out, "/canonical/device/title"));
    assert(dm_shared_account_dir(selected, out, 5) == -1 && !out[0]);
    unsetenv("DM_DUET_ACCOUNT_SAVE");
    assert(dm_shared_account_dir(selected, out, sizeof out) == -1);
    assert(dm_shared_device_dir(out, sizeof out) == 1);
    setenv("DM_DUET_ACCOUNT_UID", "invalid", 1);
    assert(!dm_shared_uid(selected));
    unsetenv("DM_DUET_DEVICE_SAVE");
    assert(dm_shared_device_dir(out, sizeof out) == -1 && !out[0]);
    return 0;
}
