package com.commutewatch.alerts;

import java.time.Instant;
import java.util.UUID;

import com.commutewatch.commutes.CommuteDto.Preferences;
import com.commutewatch.monitoring.Assessment.Type;

public record AlertChanged(UUID id, int revision, String transition, Type type, String title,
                           String message, Instant time, Preferences preferences) {}
