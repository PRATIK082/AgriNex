package com.agrinex.soil.core.data.db

import androidx.room.Embedded
import androidx.room.Relation

data class ScanWithChannels(
    @Embedded val scan: ScanEntity,
    @Relation(parentColumn = "scanId", entityColumn = "scanId")
    val channels: List<ChannelEntity>,
)

data class SampleWithScans(
    @Embedded val sample: SampleEntity,
    @Relation(parentColumn = "sampleId", entityColumn = "sampleId")
    val scans: List<ScanEntity>,
)
