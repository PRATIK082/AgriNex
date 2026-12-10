/* SPDX-License-Identifier: Apache-2.0 */
/*
 * SoftAP + mDNS bring-up for the soil analyser. The access point is isolated
 * from any station network: the phone talks to the device directly.
 */
#ifndef AGX_WIFI_H
#define AGX_WIFI_H

#include "esp_err.h"

#include <stdbool.h>

#ifdef __cplusplus
extern "C" {
#endif

/* Starts the WPA2 SoftAP and advertises _agrinex-soil._tcp via mDNS. */
esp_err_t agx_wifi_start(void);
void agx_wifi_stop(void);

const char *agx_wifi_ssid(void);
bool agx_wifi_ap_active(void);

#ifdef __cplusplus
}
#endif

#endif /* AGX_WIFI_H */
