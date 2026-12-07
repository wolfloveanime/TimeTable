package com.ulan.timetable.model;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/** Two-week schedule downloaded for one SibSU group. */
public final class SibsuSchedule {
    @NonNull
    private final List<Week> firstWeek;
    @NonNull
    private final List<Week> secondWeek;
    @NonNull
    private final List<Exam> session;

    public SibsuSchedule(@NonNull List<Week> firstWeek, @NonNull List<Week> secondWeek) {
        this(firstWeek, secondWeek, new ArrayList<Exam>());
    }

    public SibsuSchedule(@NonNull List<Week> firstWeek, @NonNull List<Week> secondWeek, @NonNull List<Exam> session) {
        this.firstWeek = new ArrayList<>(firstWeek);
        this.secondWeek = new ArrayList<>(secondWeek);
        this.session = new ArrayList<>(session);
    }

    @NonNull
    public List<Week> getFirstWeek() {
        return new ArrayList<>(firstWeek);
    }

    @NonNull
    public List<Week> getSecondWeek() {
        return new ArrayList<>(secondWeek);
    }

    @NonNull
    public List<Exam> getSession() {
        return new ArrayList<>(session);
    }

    public int getLessonCount() {
        return firstWeek.size() + secondWeek.size();
    }

    public int getSessionCount() {
        return session.size();
    }

    public int getTotalEntryCount() {
        return getLessonCount() + getSessionCount();
    }
}
