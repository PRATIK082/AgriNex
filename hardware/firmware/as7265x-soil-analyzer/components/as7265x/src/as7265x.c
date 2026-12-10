/* SPDX-License-Identifier: Apache-2.0 */
#include "as7265x.h"

#include "as7265x_regs.h"

#include <string.h>

const char *as7265x_status_str(as7265x_status_t status)
{
    switch (status) {
    case AS7265X_OK:
        return "ok";
    case AS7265X_ERR_ARG:
        return "invalid_argument";
    case AS7265X_ERR_IO:
        return "io_error";
    case AS7265X_ERR_TIMEOUT:
        return "timeout";
    case AS7265X_ERR_PROTOCOL:
        return "protocol_error";
    case AS7265X_ERR_NOT_READY:
        return "not_ready";
    default:
        return "unknown";
    }
}

static void delay_ms(as7265x_t *dev, uint32_t ms)
{
    if (dev->bus.delay_ms != NULL) {
        dev->bus.delay_ms(dev->bus.ctx, ms);
    }
}

static as7265x_status_t wait_status(as7265x_t *dev, uint8_t mask)
{
    uint32_t waited = 0;

    while (waited <= dev->timeout_ms) {
        uint8_t status = 0;
        if (dev->bus.read(dev->bus.ctx, AS7265X_REG_STATUS, &status, 1) != 0) {
            return AS7265X_ERR_IO;
        }
        if ((status & mask) != 0u) {
            return AS7265X_OK;
        }
        delay_ms(dev, 1u);
        waited++;
    }
    return AS7265X_ERR_TIMEOUT;
}

as7265x_status_t as7265x_read_virtual(as7265x_t *dev, uint8_t vreg, uint8_t *value)
{
    uint8_t command = vreg;

    as7265x_status_t status;

    if (dev == NULL || value == NULL || dev->bus.write == NULL || dev->bus.read == NULL) {
        return AS7265X_ERR_ARG;
    }
    /* A previous READ consumes RX_VALID; the flag is set again by this write. */
    if (dev->bus.write(dev->bus.ctx, &command, 1) != 0) {
        return AS7265X_ERR_IO;
    }
    status = wait_status(dev, AS7265X_STATUS_RX_VALID);
    if (status != AS7265X_OK) {
        return status;
    }
    if (dev->bus.read(dev->bus.ctx, AS7265X_REG_READ, value, 1) != 0) {
        return AS7265X_ERR_IO;
    }
    return AS7265X_OK;
}

as7265x_status_t as7265x_write_virtual(as7265x_t *dev, uint8_t vreg, uint8_t value)
{
    uint8_t command[2];
    as7265x_status_t status;

    if (dev == NULL || dev->bus.write == NULL || dev->bus.read == NULL) {
        return AS7265X_ERR_ARG;
    }
    command[0] = vreg;
    command[1] = value;
    if (dev->bus.write(dev->bus.ctx, command, sizeof(command)) != 0) {
        return AS7265X_ERR_IO;
    }
    status = wait_status(dev, AS7265X_STATUS_TX_VALID);
    if (status != AS7265X_OK) {
        return status;
    }
    return AS7265X_OK;
}

as7265x_status_t as7265x_select_device(as7265x_t *dev, uint8_t device)
{
    uint8_t selected = 0;
    as7265x_status_t status;

    if (device >= AS7265X_DEVICES) {
        return AS7265X_ERR_ARG;
    }
    status = as7265x_write_virtual(dev, AS7265X_VREG_DEVICE_SELECT, device);
    if (status != AS7265X_OK) {
        return status;
    }
    status = as7265x_read_virtual(dev, AS7265X_VREG_DEVICE_SELECT, &selected);
    if (status != AS7265X_OK) {
        return status;
    }
    if ((selected & AS7265X_DEVICE_SELECT_MASK) != device) {
        return AS7265X_ERR_PROTOCOL;
    }
    return AS7265X_OK;
}

as7265x_status_t as7265x_init(as7265x_t *dev, const as7265x_bus_t *bus)
{
    if (dev == NULL || bus == NULL || bus->write == NULL || bus->read == NULL) {
        return AS7265X_ERR_ARG;
    }
    memset(dev, 0, sizeof(*dev));
    dev->bus = *bus;
    dev->gain = 16;
    dev->integration_ms_x100 = 2780; /* 27.8 ms, a safe bench default */
    dev->bulb_current_ma = 50;
    dev->timeout_ms = 2000;
    return AS7265X_OK;
}

as7265x_status_t as7265x_probe(as7265x_t *dev, uint8_t *hw_version_high,
                               uint8_t *hw_version_low, bool *slaves_present)
{
    uint8_t high = 0;
    uint8_t low = 0;
    uint8_t select = 0;
    as7265x_status_t status;

    if (dev == NULL || hw_version_high == NULL || hw_version_low == NULL ||
        slaves_present == NULL) {
        return AS7265X_ERR_ARG;
    }
    status = as7265x_read_virtual(dev, AS7265X_VREG_HW_VERSION_HIGH, &high);
    if (status != AS7265X_OK) {
        return status;
    }
    status = as7265x_read_virtual(dev, AS7265X_VREG_HW_VERSION_LOW, &low);
    if (status != AS7265X_OK) {
        return status;
    }
    status = as7265x_read_virtual(dev, AS7265X_VREG_DEVICE_SELECT, &select);
    if (status != AS7265X_OK) {
        return status;
    }
    *hw_version_high = high;
    *hw_version_low = low;
    *slaves_present = (select & AS7265X_DEVICE_SLAVE_PRESENT_MASK) ==
                      AS7265X_DEVICE_SLAVE_PRESENT_BOTH;
    return AS7265X_OK;
}

as7265x_status_t as7265x_reset(as7265x_t *dev)
{
    as7265x_status_t status;

    status = as7265x_write_virtual(dev, AS7265X_VREG_CONFIG, AS7265X_CONFIG_RESET);
    if (status != AS7265X_OK) {
        return status;
    }
    /* The triad reloads firmware from EEPROM after reset. */
    delay_ms(dev, 1200u);
    return as7265x_select_device(dev, AS7265X_DEVICE_MASTER);
}

as7265x_status_t as7265x_set_gain(as7265x_t *dev, uint8_t gain)
{
    uint8_t reg;
    uint8_t config = 0;
    as7265x_status_t status;

    switch (gain) {
    case 1:
        reg = AS7265X_GAIN_REG_1X;
        break;
    case 3:
        reg = AS7265X_GAIN_REG_3_7X;
        break;
    case 16:
        reg = AS7265X_GAIN_REG_16X;
        break;
    case 64:
        reg = AS7265X_GAIN_REG_64X;
        break;
    default:
        return AS7265X_ERR_ARG;
    }
    if (as7265x_select_device(dev, AS7265X_DEVICE_MASTER) != AS7265X_OK) {
        return AS7265X_ERR_IO;
    }
    status = as7265x_read_virtual(dev, AS7265X_VREG_CONFIG, &config);
    if (status != AS7265X_OK) {
        return status;
    }
    config = (uint8_t)((config & (uint8_t)~AS7265X_CONFIG_GAIN_MASK) |
                       (uint8_t)(reg << AS7265X_CONFIG_GAIN_SHIFT));
    status = as7265x_write_virtual(dev, AS7265X_VREG_CONFIG, config);
    if (status == AS7265X_OK) {
        dev->gain = gain;
    }
    return status;
}

as7265x_status_t as7265x_set_integration_ms(as7265x_t *dev, double ms)
{
    double cycles_f;
    uint8_t cycles;
    as7265x_status_t status;

    if (!(ms >= AS7265X_INTEGRATION_MS_PER_CYCLE)) {
        return AS7265X_ERR_ARG;
    }
    cycles_f = (ms / AS7265X_INTEGRATION_MS_PER_CYCLE) - 1.0;
    if (cycles_f < 0.0) {
        cycles_f = 0.0;
    }
    if (cycles_f > (double)AS7265X_INTEGRATION_MAX_CYCLES) {
        cycles_f = (double)AS7265X_INTEGRATION_MAX_CYCLES;
    }
    cycles = (uint8_t)(cycles_f + 0.5);

    if (as7265x_select_device(dev, AS7265X_DEVICE_MASTER) != AS7265X_OK) {
        return AS7265X_ERR_IO;
    }
    status = as7265x_write_virtual(dev, AS7265X_VREG_INTEGRATION_TIME, cycles);
    if (status != AS7265X_OK) {
        return status;
    }
    dev->integration_ms_x100 =
        (uint16_t)((double)(cycles + 1u) * AS7265X_INTEGRATION_MS_PER_CYCLE * 100.0 + 0.5);
    return AS7265X_OK;
}

static uint8_t current_code(uint16_t ma)
{
    if (ma <= 12u) {
        return AS7265X_LED_CURRENT_STEP_12_5MA;
    }
    if (ma <= 25u) {
        return AS7265X_LED_CURRENT_STEP_25MA;
    }
    if (ma <= 50u) {
        return AS7265X_LED_CURRENT_STEP_50MA;
    }
    return AS7265X_LED_CURRENT_STEP_100MA;
}

as7265x_status_t as7265x_set_bulb_current(as7265x_t *dev, uint16_t ma)
{
    if (ma < 12u || ma > 100u) {
        return AS7265X_ERR_ARG;
    }
    dev->bulb_current_ma = ma;
    /* Apply immediately if a bulb is on. */
    for (uint8_t device = 0; device < AS7265X_DEVICES; device++) {
        uint8_t value = 0;
        as7265x_status_t status;
        if (as7265x_select_device(dev, device) != AS7265X_OK) {
            return AS7265X_ERR_IO;
        }
        status = as7265x_read_virtual(dev, AS7265X_VREG_LED_CONFIG, &value);
        if (status != AS7265X_OK) {
            return status;
        }
        if ((value & AS7265X_LED_CONFIG_BULB_ENABLE) != 0u) {
            value = (uint8_t)((value & (uint8_t)~AS7265X_LED_CONFIG_BULB_CURRENT_MASK) |
                              (uint8_t)(current_code(dev->bulb_current_ma)
                                        << AS7265X_LED_CONFIG_BULB_CURRENT_SHIFT));
            status = as7265x_write_virtual(dev, AS7265X_VREG_LED_CONFIG, value);
            if (status != AS7265X_OK) {
                return status;
            }
        }
    }
    return AS7265X_OK;
}

as7265x_status_t as7265x_set_bulb(as7265x_t *dev, uint8_t device, bool on)
{
    if (dev == NULL || device >= AS7265X_DEVICES) {
        return AS7265X_ERR_ARG;
    }
    for (uint8_t index = 0; index < AS7265X_DEVICES; index++) {
        uint8_t value = 0;
        as7265x_status_t status;

        if (as7265x_select_device(dev, index) != AS7265X_OK) {
            return AS7265X_ERR_IO;
        }
        status = as7265x_read_virtual(dev, AS7265X_VREG_LED_CONFIG, &value);
        if (status != AS7265X_OK) {
            return status;
        }
        value = (uint8_t)(value & (uint8_t)~AS7265X_LED_CONFIG_BULB_ENABLE);
        if (on && index == device) {
            value |= AS7265X_LED_CONFIG_BULB_ENABLE;
            value = (uint8_t)((value & (uint8_t)~AS7265X_LED_CONFIG_BULB_CURRENT_MASK) |
                              (uint8_t)(current_code(dev->bulb_current_ma)
                                        << AS7265X_LED_CONFIG_BULB_CURRENT_SHIFT));
        }
        status = as7265x_write_virtual(dev, AS7265X_VREG_LED_CONFIG, value);
        if (status != AS7265X_OK) {
            return status;
        }
    }
    return AS7265X_OK;
}

as7265x_status_t as7265x_set_bulbs(as7265x_t *dev, bool white, bool uv, bool ir)
{
    if (dev == NULL) {
        return AS7265X_ERR_ARG;
    }
    const bool wanted[AS7265X_DEVICES] = {white, uv, ir};
    for (uint8_t index = 0; index < AS7265X_DEVICES; index++) {
        uint8_t value = 0;
        as7265x_status_t status;

        if (as7265x_select_device(dev, index) != AS7265X_OK) {
            return AS7265X_ERR_IO;
        }
        status = as7265x_read_virtual(dev, AS7265X_VREG_LED_CONFIG, &value);
        if (status != AS7265X_OK) {
            return status;
        }
        value = (uint8_t)(value & (uint8_t)~AS7265X_LED_CONFIG_BULB_ENABLE);
        if (wanted[index]) {
            value |= AS7265X_LED_CONFIG_BULB_ENABLE;
            value = (uint8_t)((value & (uint8_t)~AS7265X_LED_CONFIG_BULB_CURRENT_MASK) |
                              (uint8_t)(current_code(dev->bulb_current_ma)
                                        << AS7265X_LED_CONFIG_BULB_CURRENT_SHIFT));
        }
        status = as7265x_write_virtual(dev, AS7265X_VREG_LED_CONFIG, value);
        if (status != AS7265X_OK) {
            return status;
        }
    }
    return AS7265X_OK;
}

as7265x_status_t as7265x_set_indicator(as7265x_t *dev, bool on)
{
    uint8_t value = 0;
    as7265x_status_t status;

    if (as7265x_select_device(dev, AS7265X_DEVICE_MASTER) != AS7265X_OK) {
        return AS7265X_ERR_IO;
    }
    status = as7265x_read_virtual(dev, AS7265X_VREG_LED_CONFIG, &value);
    if (status != AS7265X_OK) {
        return status;
    }
    if (on) {
        value |= AS7265X_LED_CONFIG_INDICATOR_ENABLE;
    } else {
        value = (uint8_t)(value & (uint8_t)~AS7265X_LED_CONFIG_INDICATOR_ENABLE);
    }
    return as7265x_write_virtual(dev, AS7265X_VREG_LED_CONFIG, value);
}

static as7265x_status_t measure_device(as7265x_t *dev, uint8_t device,
                                       uint16_t out[6])
{
    uint8_t config = 0;
    uint8_t gain_reg;
    uint8_t ready = 0;
    uint32_t waited = 0;
    as7265x_status_t status;

    switch (dev->gain) {
    case 1:
        gain_reg = AS7265X_GAIN_REG_1X;
        break;
    case 3:
        gain_reg = AS7265X_GAIN_REG_3_7X;
        break;
    case 64:
        gain_reg = AS7265X_GAIN_REG_64X;
        break;
    case 16:
    default:
        gain_reg = AS7265X_GAIN_REG_16X;
        break;
    }

    status = as7265x_select_device(dev, device);
    if (status != AS7265X_OK) {
        return status;
    }
    status = as7265x_read_virtual(dev, AS7265X_VREG_CONFIG, &config);
    if (status != AS7265X_OK) {
        return status;
    }
    config = (uint8_t)((config & (uint8_t)~AS7265X_CONFIG_GAIN_MASK) |
                       (uint8_t)(gain_reg << AS7265X_CONFIG_GAIN_SHIFT));
    config = (uint8_t)((config & (uint8_t)~AS7265X_CONFIG_MODE_MASK) |
                       (uint8_t)(AS7265X_MODE_6CHAN_ONE_SHOT << AS7265X_CONFIG_MODE_SHIFT));
    status = as7265x_write_virtual(dev, AS7265X_VREG_CONFIG, config);
    if (status != AS7265X_OK) {
        return status;
    }

    while (waited <= dev->timeout_ms) {
        status = as7265x_read_virtual(dev, AS7265X_VREG_CONFIG, &ready);
        if (status != AS7265X_OK) {
            return status;
        }
        if ((ready & AS7265X_CONFIG_DATA_READY) != 0u) {
            break;
        }
        delay_ms(dev, AS7265X_INTEGRATION_POLL_MS);
        waited += AS7265X_INTEGRATION_POLL_MS;
    }
    if (waited > dev->timeout_ms) {
        return AS7265X_ERR_TIMEOUT;
    }

    for (uint8_t slot = 0; slot < 6u; slot++) {
        uint8_t high = 0;
        uint8_t low = 0;

        status = as7265x_read_virtual(
            dev, (uint8_t)(AS7265X_VREG_RAW_BASE + slot * 2u), &high);
        if (status != AS7265X_OK) {
            return status;
        }
        status = as7265x_read_virtual(
            dev, (uint8_t)(AS7265X_VREG_RAW_BASE + slot * 2u + 1u), &low);
        if (status != AS7265X_OK) {
            return status;
        }
        out[slot] = (uint16_t)(((uint16_t)high << 8) | low);
    }
    return AS7265X_OK;
}

as7265x_status_t as7265x_measure(as7265x_t *dev, uint16_t raw[AS7265X_CHANNELS])
{
    uint16_t slots[6];
    as7265x_status_t status;

    if (dev == NULL || raw == NULL) {
        return AS7265X_ERR_ARG;
    }
    /* AS7265x channel allocation is interleaved, not sequential:
     *   AS72653 A..F = 410,435,460,485,510,535  -> logical 0..5
     *   AS72652 G..L = 560,585,645,705,900,940  -> logical 6,7,9,11,16,17
     *   AS72651 R..W = 610,680,730,760,810,860  -> logical 8,10,12..15
     * Keeping the mapping here is the single wavelength contract. */
    static const uint8_t channel_map[AS7265X_DEVICES][6] = {
        {8, 10, 12, 13, 14, 15}, /* AS72651 master */
        {6, 7, 9, 11, 16, 17},   /* AS72652 visible */
        {0, 1, 2, 3, 4, 5},      /* AS72653 UV */
    };

    for (uint8_t device = 0; device < AS7265X_DEVICES; ++device) {
        status = measure_device(dev, device, slots);
        if (status != AS7265X_OK) {
            return status;
        }
        for (uint8_t slot = 0; slot < 6u; ++slot) {
            raw[channel_map[device][slot]] = slots[slot];
        }
    }
    /* Leave the triad on its master so later single-device reads are explicit. */
    return as7265x_select_device(dev, AS7265X_DEVICE_MASTER);
}

as7265x_status_t as7265x_read_temperature(as7265x_t *dev, double celsius[AS7265X_DEVICES])
{
    if (dev == NULL || celsius == NULL) {
        return AS7265X_ERR_ARG;
    }
    for (uint8_t device = 0; device < AS7265X_DEVICES; device++) {
        uint8_t raw = 0;
        as7265x_status_t status;

        status = as7265x_select_device(dev, device);
        if (status != AS7265X_OK) {
            return status;
        }
        status = as7265x_read_virtual(dev, AS7265X_VREG_TEMPERATURE, &raw);
        if (status != AS7265X_OK) {
            return status;
        }
        celsius[device] = (double)(int8_t)raw;
    }
    return AS7265X_OK;
}
