/* SPDX-License-Identifier: Apache-2.0 */
#include "test_util.h"

#include "as7265x.h"
#include "as7265x_regs.h"

#include <string.h>

/* Minimal AS7265x model: one virtual-register bank shared by the selected
 * device, per-device raw slots and temperatures, and the STATUS handshake. */
typedef struct {
    uint8_t status;
    uint8_t pending_vreg;
    uint8_t last_value;
    uint8_t vregs[3][256];
    uint8_t selected;
    uint8_t slave_bits;
    uint8_t raw[3][6];
    int8_t temperature[3];
    int fail_reads;
    int writes;
    int reads;
} fake_bus_t;

static int fake_write(void *ctx, const uint8_t *data, size_t len)
{
    fake_bus_t *fake = (fake_bus_t *)ctx;

    if (fake == NULL || data == NULL || len == 0u) {
        return -1;
    }
    fake->writes++;
    if (len == 1u) {
        fake->pending_vreg = data[0];
        fake->status |= AS7265X_STATUS_RX_VALID;
        return 0;
    }
    if (len == 2u) {
        if (data[0] == AS7265X_VREG_DEVICE_SELECT) {
            fake->selected = (uint8_t)(data[1] & AS7265X_DEVICE_SELECT_MASK);
        } else {
            fake->vregs[fake->selected][data[0]] = data[1];
            if (data[0] == AS7265X_VREG_CONFIG &&
                ((data[1] & AS7265X_CONFIG_MODE_MASK) >> AS7265X_CONFIG_MODE_SHIFT) ==
                    AS7265X_MODE_6CHAN_ONE_SHOT) {
                fake->vregs[fake->selected][AS7265X_VREG_CONFIG] |=
                    AS7265X_CONFIG_DATA_READY;
            }
        }
        fake->status |= AS7265X_STATUS_TX_VALID;
        return 0;
    }
    return -1;
}

static int fake_read(void *ctx, uint8_t reg, uint8_t *out, size_t len)
{
    fake_bus_t *fake = (fake_bus_t *)ctx;

    if (fake == NULL || out == NULL || len != 1u) {
        return -1;
    }
    if (fake->fail_reads > 0) {
        fake->fail_reads--;
        return -1;
    }
    fake->reads++;
    if (reg == AS7265X_REG_STATUS) {
        *out = fake->status;
        return 0;
    }
    if (reg == AS7265X_REG_READ) {
        uint8_t vreg = fake->pending_vreg;
        if (vreg >= AS7265X_VREG_RAW_BASE && vreg < AS7265X_VREG_RAW_BASE + 12u) {
            uint8_t offset = (uint8_t)(vreg - AS7265X_VREG_RAW_BASE);
            uint8_t slot = (uint8_t)(offset / 2u);
            uint16_t value = fake->raw[fake->selected][slot];
            *out = (offset % 2u == 0u) ? (uint8_t)(value >> 8) : (uint8_t)(value & 0xFFu);
        } else if (vreg == AS7265X_VREG_TEMPERATURE) {
            *out = (uint8_t)fake->temperature[fake->selected];
        } else if (vreg == AS7265X_VREG_DEVICE_SELECT) {
            *out = (uint8_t)(fake->selected | fake->slave_bits);
        } else {
            *out = fake->vregs[fake->selected][vreg];
        }
        fake->last_value = *out;
        fake->status &= (uint8_t)~AS7265X_STATUS_RX_VALID;
        return 0;
    }
    return -1;
}

static void fake_delay(void *ctx, uint32_t ms)
{
    (void)ctx;
    (void)ms;
}

static void fake_init(fake_bus_t *fake)
{
    memset(fake, 0, sizeof(*fake));
    fake->slave_bits = AS7265X_DEVICE_SLAVE_PRESENT_BOTH;
    for (uint8_t device = 0; device < 3; device++) {
        fake->vregs[device][AS7265X_VREG_HW_VERSION_HIGH] = 0x40;
        fake->vregs[device][AS7265X_VREG_HW_VERSION_LOW] = 0x41;
        fake->temperature[device] = (int8_t)(24 + device);
        for (uint8_t slot = 0; slot < 6u; slot++) {
            fake->raw[device][slot] = (uint16_t)(1000u * (device + 1u) + slot);
        }
    }
}

static void make_driver(as7265x_t *dev, fake_bus_t *fake)
{
    as7265x_bus_t bus;

    fake_init(fake);
    bus.write = fake_write;
    bus.read = fake_read;
    bus.delay_ms = fake_delay;
    bus.ctx = fake;
    CHECK_EQ_INT(as7265x_init(dev, &bus), AS7265X_OK);
    dev->timeout_ms = 20;
}

void test_as7265x(void)
{
    as7265x_t dev;
    fake_bus_t fake;
    uint8_t high = 0;
    uint8_t low = 0;
    bool present = false;

    /* Probe returns versions and both-satellite presence. */
    make_driver(&dev, &fake);
    CHECK_EQ_INT(as7265x_probe(&dev, &high, &low, &present), AS7265X_OK);
    CHECK_EQ_INT(high, 0x40);
    CHECK_EQ_INT(low, 0x41);
    CHECK(present);

    /* Missing satellite is reported, not silently accepted. */
    make_driver(&dev, &fake);
    fake.slave_bits = 0x00;
    CHECK_EQ_INT(as7265x_probe(&dev, &high, &low, &present), AS7265X_OK);
    CHECK(!present);

    /* Gain and integration are written with the documented encodings. */
    make_driver(&dev, &fake);
    CHECK_EQ_INT(as7265x_set_gain(&dev, 64), AS7265X_OK);
    CHECK_EQ_INT((fake.vregs[fake.selected][AS7265X_VREG_CONFIG] &
                  AS7265X_CONFIG_GAIN_MASK) >>
                     AS7265X_CONFIG_GAIN_SHIFT,
                 AS7265X_GAIN_REG_64X);
    CHECK_EQ_INT(as7265x_set_integration_ms(&dev, 140.0), AS7265X_OK);
    CHECK_EQ_INT(fake.vregs[fake.selected][AS7265X_VREG_INTEGRATION_TIME], 49);
    CHECK_EQ_INT(dev.integration_ms_x100, 13900);
    CHECK_EQ_INT(as7265x_set_gain(&dev, 7), AS7265X_ERR_ARG);

    /* Measurement reorders the interleaved AS7265x allocation into ascending
     * wavelength slots and reassembles big-endian counts:
     * UV slots 0..5, VIS 6,7,9,11,16,17, master 8,10,12..15. */
    make_driver(&dev, &fake);
    {
        uint16_t raw[AS7265X_CHANNELS];
        CHECK_EQ_INT(as7265x_measure(&dev, raw), AS7265X_OK);
        for (uint8_t slot = 0; slot < 6u; slot++) {
            CHECK_EQ_INT(raw[slot], fake.raw[2][slot]);
        }
        CHECK_EQ_INT(raw[6], fake.raw[1][0]);
        CHECK_EQ_INT(raw[7], fake.raw[1][1]);
        CHECK_EQ_INT(raw[8], fake.raw[0][0]);
        CHECK_EQ_INT(raw[9], fake.raw[1][2]);
        CHECK_EQ_INT(raw[10], fake.raw[0][1]);
        CHECK_EQ_INT(raw[11], fake.raw[1][3]);
        for (uint8_t slot = 2; slot < 6u; slot++) {
            CHECK_EQ_INT(raw[10u + slot], fake.raw[0][slot]);
        }
        CHECK_EQ_INT(raw[16], fake.raw[1][4]);
        CHECK_EQ_INT(raw[17], fake.raw[1][5]);
        CHECK_EQ_INT(fake.selected, AS7265X_DEVICE_MASTER);
        CHECK(fake.reads > 0);
    }

    /* Only the selected bulb is enabled; current code is applied to it. */
    make_driver(&dev, &fake);
    CHECK_EQ_INT(as7265x_set_bulb_current(&dev, 100), AS7265X_OK);
    CHECK_EQ_INT(as7265x_set_bulb(&dev, AS7265X_BULB_WHITE_DEVICE, true), AS7265X_OK);
    for (uint8_t device = 0; device < 3u; device++) {
        uint8_t value = 0xFF;
        uint8_t expected = device == AS7265X_BULB_WHITE_DEVICE
                               ? AS7265X_LED_CONFIG_BULB_ENABLE |
                                     (AS7265X_LED_CURRENT_STEP_100MA
                                      << AS7265X_LED_CONFIG_BULB_CURRENT_SHIFT)
                               : 0u;
        /* Read each device's LED_CONFIG back through the driver. */
        CHECK_EQ_INT(as7265x_select_device(&dev, device), AS7265X_OK);
        CHECK_EQ_INT(as7265x_read_virtual(&dev, AS7265X_VREG_LED_CONFIG, &value),
                     AS7265X_OK);
        CHECK_EQ_INT(value, expected);
    }

    /* Multi-bulb combinations enable exactly the requested devices. */
    make_driver(&dev, &fake);
    CHECK_EQ_INT(as7265x_set_bulb_current(&dev, 100), AS7265X_OK);
    CHECK_EQ_INT(as7265x_set_bulbs(&dev, true, false, true), AS7265X_OK);
    for (uint8_t device = 0; device < 3u; device++) {
        uint8_t value = 0;
        bool wanted = device == AS7265X_BULB_WHITE_DEVICE ||
                      device == AS7265X_BULB_IR_DEVICE;
        uint8_t expected = wanted
                               ? AS7265X_LED_CONFIG_BULB_ENABLE |
                                     (AS7265X_LED_CURRENT_STEP_100MA
                                      << AS7265X_LED_CONFIG_BULB_CURRENT_SHIFT)
                               : 0u;
        CHECK_EQ_INT(as7265x_select_device(&dev, device), AS7265X_OK);
        CHECK_EQ_INT(as7265x_read_virtual(&dev, AS7265X_VREG_LED_CONFIG, &value),
                     AS7265X_OK);
        CHECK_EQ_INT(value, expected);
    }

    /* A bus failure surfaces as an error, never as stale counts. */
    make_driver(&dev, &fake);
    fake.fail_reads = 1;
    {
        uint16_t raw[AS7265X_CHANNELS];
        CHECK_EQ_INT(as7265x_measure(&dev, raw), AS7265X_ERR_IO);
    }

    /* Temperatures are signed per device. */
    make_driver(&dev, &fake);
    fake.temperature[1] = -3;
    {
        double celsius[AS7265X_DEVICES];
        CHECK_EQ_INT(as7265x_read_temperature(&dev, celsius), AS7265X_OK);
        CHECK_NEAR(celsius[0], 24.0, 0.001);
        CHECK_NEAR(celsius[1], -3.0, 0.001);
        CHECK_NEAR(celsius[2], 26.0, 0.001);
    }
}
