package com.rs485npk.domain.model

enum class ThemeType {
    MODERN,
    INDUSTRIAL
}

enum class PollingMode {
    SIMULTANEOUS,
    SEQUENTIAL
}

enum class BaudRate(val value: Int) {
    BAUD_9600(9600),
    BAUD_19200(19200),
    BAUD_38400(38400),
    BAUD_57600(57600),
    BAUD_115200(115200)
}

enum class Parity {
    NONE,
    ODD,
    EVEN
}

enum class StopBits(val value: Int) {
    ONE(1),
    TWO(2)
}
