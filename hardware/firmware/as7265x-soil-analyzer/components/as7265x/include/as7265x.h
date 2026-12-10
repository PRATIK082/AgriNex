/* SPDX-License-Identifier: Apache-2.0 */
/*
 * Portable AS7265x driver (triad: AS72651 master + AS72652/AS72653 satellites).
 *
 * The driver talks only through the as7265x_bus_t callbacks, so the same code
 * runs on the ESP32 (i2c_master) and on a development host with a fake bus.
 * Register addresses follow as7265x_regs.h; the virtual-register handshake is
 * implemented here and is not exposed to callers.
 *
 * The 18 detector channels are returned in ascending wavelength order
 * (410..940 nm). The physical allocation is interleaved: AS72653 A..F covers
 * 410..535 nm, AS72652 G..L covers 560..705 + 900/940 nm and AS72651 R..W
 * covers 610..860 nm. This ordering is the contract used by agx_core.
 */
#ifndef AS7265X_H
#define AS7265X_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

#define AS7265X_CHANNELS 18
#define AS7265X_DEVICES 3

/* Virtual device indices used by DEVICE_SELECT (0x4F). */
#define AS7265X_DEVICE_MASTER 0u /* AS72651: 610..860 nm (R..W) */
#define AS7265X_DEVICE_VIS 1u    /* AS72652: 560..705 + 900/940 nm (G..L) */
#define AS7265X_DEVICE_UV 2u     /* AS72653: 410..535 nm (A..F) */

/* On-board LED wiring is board-specific. These defaults follow the SparkFun
 * Triad example sketches (white on device 0) and MUST be confirmed against the
 * schematic and the bench bring-up checklist before trusting illumination
 * metadata. Override at build time if the board differs. */
#ifndef AS7265X_BULB_WHITE_DEVICE
#define AS7265X_BULB_WHITE_DEVICE 0u
#endif
#ifndef AS7265X_BULB_UV_DEVICE
#define AS7265X_BULB_UV_DEVICE 1u
#endif
#ifndef AS7265X_BULB_IR_DEVICE
#define AS7265X_BULB_IR_DEVICE 2u
#endif

typedef enum {
    AS7265X_OK = 0,
    AS7265X_ERR_ARG,
    AS7265X_ERR_IO,
    AS7265X_ERR_TIMEOUT,
    AS7265X_ERR_PROTOCOL,
    AS7265X_ERR_NOT_READY
} as7265x_status_t;

const char *as7265x_status_str(as7265x_status_t status);

/*
 * Bus callbacks. write() sends one or more bytes to the 7-bit address; read()
 * performs a repeated-start register read from `reg`. Both return 0 on
 * success. delay_ms() is optional; when NULL the driver busy-waits instead.
 */
typedef struct {
    int (*write)(void *ctx, const uint8_t *data, size_t len);
    int (*read)(void *ctx, uint8_t reg, uint8_t *out, size_t len);
    void (*delay_ms)(void *ctx, uint32_t ms);
    void *ctx;
} as7265x_bus_t;

typedef struct {
    as7265x_bus_t bus;
    uint8_t gain;             /* 1, 3, 16 or 64 */
    uint16_t integration_ms_x100;
    uint16_t bulb_current_ma;
    uint32_t timeout_ms;
} as7265x_t;

as7265x_status_t as7265x_init(as7265x_t *dev, const as7265x_bus_t *bus);

/* Reads the hardware version and the satellite-present bits. This is the
 * identity check the app relies on; a wrong chip or missing satellite fails. */
as7265x_status_t as7265x_probe(as7265x_t *dev, uint8_t *hw_version_high,
                               uint8_t *hw_version_low, bool *slaves_present);

as7265x_status_t as7265x_reset(as7265x_t *dev);
as7265x_status_t as7265x_set_gain(as7265x_t *dev, uint8_t gain);
as7265x_status_t as7265x_set_integration_ms(as7265x_t *dev, double ms);
as7265x_status_t as7265x_set_bulb_current(as7265x_t *dev, uint16_t ma);
as7265x_status_t as7265x_set_indicator(as7265x_t *dev, bool on);

/* Turn one on-board bulb on/off. `device` is AS7265X_BULB_*_DEVICE. Turning a
 * bulb on always disables the other two so illumination metadata is true. */
as7265x_status_t as7265x_set_bulb(as7265x_t *dev, uint8_t device, bool on);
/* Enable any combination of the three bulbs; this does not clear unrelated bits. */
as7265x_status_t as7265x_set_bulbs(as7265x_t *dev, bool white, bool uv, bool ir);

/* Captures one 6-channel frame per device and returns 18 counts in wavelength
 * order. A conversion error is reported instead of a partially filled array;
 * callers must not treat stale slots as measurements. */
as7265x_status_t as7265x_measure(as7265x_t *dev, uint16_t raw[AS7265X_CHANNELS]);

/* Chip temperatures in device order (master, visible, UV). */
as7265x_status_t as7265x_read_temperature(as7265x_t *dev, double celsius[AS7265X_DEVICES]);

/* Exposed for host tests and bench diagnostics. */
as7265x_status_t as7265x_read_virtual(as7265x_t *dev, uint8_t vreg, uint8_t *value);
as7265x_status_t as7265x_write_virtual(as7265x_t *dev, uint8_t vreg, uint8_t value);
as7265x_status_t as7265x_select_device(as7265x_t *dev, uint8_t device);

#ifdef __cplusplus
}
#endif

#endif /* AS7265X_H */
