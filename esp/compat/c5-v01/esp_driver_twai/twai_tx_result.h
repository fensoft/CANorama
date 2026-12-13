/* SPDX-License-Identifier: Apache-2.0 */
#pragma once

#include <stdbool.h>
#include <stdint.h>

/* Input is buffer 0's already-masked LL status, not the whole TX status register.
 * Reject out-of-range/unmasked values rather than accidentally confirming TX.
 * Always inline: the caller executes in the cache-safe TWAI ISR.
 */
static inline __attribute__((always_inline)) bool rt3_twai_tx_status_is_success(uint32_t status)
{
    /* ESP32-C5 TXT_TOK is 0b0100; TX_DONE also reports ERR and ABT. */
    return status == 0x4U;
}
