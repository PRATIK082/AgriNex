/* SPDX-License-Identifier: Apache-2.0 */
/*
 * AS7265x virtual-register protocol constants.
 *
 * Source: AMS AS7265x datasheet and the publicly documented register use in
 * SparkFun's SparkFun_AS7265X_Arduino_Library (GPL-3.0). Only the register
 * addresses/bit meanings are used here; this file is an independent C
 * implementation. See ../../README.md "Assumptions" for details and for the
 * values that are intentionally configurable.
 */
#ifndef AS7265X_REGS_H
#define AS7265X_REGS_H

/* 7-bit I2C address of the AS72651 master. */
#define AS7265X_ADDRESS_DEFAULT 0x49

/* Physical (I2C sub-address) registers used by the virtual register bridge. */
#define AS7265X_REG_STATUS 0x00
#define AS7265X_REG_WRITE 0x01
#define AS7265X_REG_READ 0x02

/* STATUS bits (SparkFun names). */
#define AS7265X_STATUS_RX_VALID 0x01u
#define AS7265X_STATUS_TX_VALID 0x02u

/* Virtual register addresses. */
#define AS7265X_VREG_HW_VERSION_HIGH 0x00
#define AS7265X_VREG_HW_VERSION_LOW 0x01
#define AS7265X_VREG_FW_VERSION_HIGH 0x02
#define AS7265X_VREG_FW_VERSION_LOW 0x03
#define AS7265X_VREG_CONFIG 0x04
#define AS7265X_VREG_INTEGRATION_TIME 0x05
#define AS7265X_VREG_TEMPERATURE 0x06
#define AS7265X_VREG_LED_CONFIG 0x07
#define AS7265X_VREG_RAW_BASE 0x08  /* six 16-bit slots, 2 bytes apart */
#define AS7265X_VREG_CAL_BASE 0x14  /* six 32-bit float slots, 4 bytes apart */
#define AS7265X_VREG_DEVICE_SELECT 0x4F

/* CONFIG (0x04) bits. */
#define AS7265X_CONFIG_RESET 0x80u
#define AS7265X_CONFIG_INTERRUPT 0x40u
#define AS7265X_CONFIG_GAIN_MASK 0x30u
#define AS7265X_CONFIG_GAIN_SHIFT 4u
#define AS7265X_CONFIG_MODE_MASK 0x0Cu
#define AS7265X_CONFIG_MODE_SHIFT 2u
#define AS7265X_CONFIG_DATA_READY 0x02u

/* Measurement modes (CONFIG bits 3:2). */
#define AS7265X_MODE_4CHAN 0x00u
#define AS7265X_MODE_4CHAN_ALT 0x01u
#define AS7265X_MODE_6CHAN_CONTINUOUS 0x02u
#define AS7265X_MODE_6CHAN_ONE_SHOT 0x03u

/* LED_CONFIG (0x07) bits. */
#define AS7265X_LED_CONFIG_BULB_ENABLE 0x08u
#define AS7265X_LED_CONFIG_BULB_CURRENT_MASK 0x30u
#define AS7265X_LED_CONFIG_BULB_CURRENT_SHIFT 4u
#define AS7265X_LED_CONFIG_INDICATOR_CURRENT_MASK 0x06u
#define AS7265X_LED_CONFIG_INDICATOR_ENABLE 0x01u

/* Device select register low bits. */
#define AS7265X_DEVICE_SELECT_MASK 0x03u
#define AS7265X_DEVICE_SLAVE_PRESENT_MASK 0x30u
#define AS7265X_DEVICE_SLAVE_PRESENT_BOTH 0x30u

/* LED current register steps: 0=12.5, 1=25, 2=50, 3=100 mA. */
#define AS7265X_LED_CURRENT_STEP_12_5MA 0u
#define AS7265X_LED_CURRENT_STEP_25MA 1u
#define AS7265X_LED_CURRENT_STEP_50MA 2u
#define AS7265X_LED_CURRENT_STEP_100MA 3u

/* Gain register values: 0=1x, 1=3.7x, 2=16x, 3=64x. */
#define AS7265X_GAIN_REG_1X 0u
#define AS7265X_GAIN_REG_3_7X 1u
#define AS7265X_GAIN_REG_16X 2u
#define AS7265X_GAIN_REG_64X 3u

/* Integration time: 2.78 ms per cycle, register 0..255, value = cycles + 1.
 * We cap at 254 so the reported configured time stays inside the protocol
 * schema maximum of 711 ms. This is an explicit, documented trade-off. */
#define AS7265X_INTEGRATION_MS_PER_CYCLE 2.78
#define AS7265X_INTEGRATION_MAX_CYCLES 254u
#define AS7265X_INTEGRATION_POLL_MS 2u

#endif /* AS7265X_REGS_H */
