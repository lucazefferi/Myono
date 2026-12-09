package app.myono.dto;

import java.time.LocalDate;

/** One day of resting heart rate and HRV; either may be null. HRV is SDNN from HEALTHKIT and RMSSD from HEALTH_CONNECT. */
public record HealthHeartView(String provider, LocalDate day, Integer restingBpm, Integer hrvMs) {}
