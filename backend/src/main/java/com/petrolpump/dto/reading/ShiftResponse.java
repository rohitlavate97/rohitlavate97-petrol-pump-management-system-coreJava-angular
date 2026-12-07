package com.petrolpump.dto.reading;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.time.LocalTime;

/** A shift definition; times are local times of the business time zone ("06:00:00"). */
@JsonPropertyOrder({"id", "name", "startTime", "endTime", "crossesMidnight", "graceMinutes"})
public record ShiftResponse(long id, String name, LocalTime startTime, LocalTime endTime, boolean crossesMidnight, int graceMinutes) {
}
