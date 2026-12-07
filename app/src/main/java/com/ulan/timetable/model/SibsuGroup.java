package com.ulan.timetable.model;

import androidx.annotation.NonNull;

/** A group or teacher returned by the SibSU timetable search endpoint. */
public final class SibsuGroup {
    private final int id;
    private final String name;

    public SibsuGroup(int id, @NonNull String name) {
        this.id = id;
        this.name = name;
    }

    public int getId() {
        return id;
    }

    @NonNull
    public String getName() {
        return name;
    }

    @NonNull
    @Override
    public String toString() {
        return name;
    }
}
