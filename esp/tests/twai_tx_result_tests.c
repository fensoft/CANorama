/* SPDX-License-Identifier: Apache-2.0 */
#include <stdio.h>
#include "../compat/c5-v01/esp_driver_twai/twai_tx_result.h"

/* Catch false confirmation of pending, failed, aborted, empty or unknown states. */
int main(void)
{
    const bool expected[16] = {
        false, false, false, false, true, false, false, false,
        false, false, false, false, false, false, false, false,
    };
    unsigned checks = 0;
    for (uint32_t status = 0; status < 16; ++status) {
        if (rt3_twai_tx_status_is_success(status) != expected[status]) {
            fprintf(stderr, "status %u: expected success=%d\n", (unsigned)status, expected[status]);
            return 1;
        }
        ++checks;
    }
    /* A caller accidentally passing unmasked status must fail closed, even
     * when the low nibble says TOK. Real buffer-0 LL output has no high bits. */
    const uint32_t unmasked[] = {0x14, 0x104, 0x80000004, UINT32_MAX};
    for (unsigned i = 0; i < sizeof(unmasked) / sizeof(unmasked[0]); ++i) {
        if (rt3_twai_tx_status_is_success(unmasked[i])) {
            fprintf(stderr, "unmasked status 0x%08x falsely confirmed TX\n", (unsigned)unmasked[i]);
            return 1;
        }
        ++checks;
    }
    printf("TWAI TX result: %u checks passed\n", checks);
    return 0;
}
