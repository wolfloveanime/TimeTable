package com.ulan.timetable.model;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Two-week schedule downloaded for one SibSU group or teacher. */
public final class SibsuSchedule {
    private static final Pattern BRACKETED_TAG = Pattern.compile("\\[([^\\[\\]]+)\\]");

    @NonNull
    private final List<Week> firstWeek;
    @NonNull
    private final List<Week> secondWeek;
    @NonNull
    private final List<Exam> session;
    private final boolean teacherSchedule;

    public SibsuSchedule(@NonNull List<Week> firstWeek, @NonNull List<Week> secondWeek) {
        this(firstWeek, secondWeek, new ArrayList<Exam>());
    }

    public SibsuSchedule(@NonNull List<Week> firstWeek, @NonNull List<Week> secondWeek, @NonNull List<Exam> session) {
        this(firstWeek, secondWeek, session, false);
    }

    public SibsuSchedule(@NonNull List<Week> firstWeek, @NonNull List<Week> secondWeek,
                         @NonNull List<Exam> session, boolean teacherSchedule) {
        this.firstWeek = new ArrayList<>(firstWeek);
        this.secondWeek = new ArrayList<>(secondWeek);
        this.session = new ArrayList<>(session);
        this.teacherSchedule = teacherSchedule;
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

    public boolean isTeacherSchedule() {
        return teacherSchedule;
    }

    @NonNull
    public List<String> getSubgroups() {
        List<String> subgroups = new ArrayList<>();
        collectSubgroups(firstWeekSubjects(), subgroups);
        collectSubgroups(secondWeekSubjects(), subgroups);
        List<String> sessionSubjects = new ArrayList<>();
        for (Exam exam : session) {
            sessionSubjects.add(exam.getSubject());
        }
        collectSubgroups(sessionSubjects, subgroups);
        Collections.sort(subgroups, String.CASE_INSENSITIVE_ORDER);
        return subgroups;
    }

    @NonNull
    private List<String> firstWeekSubjects() {
        List<String> subjects = new ArrayList<>();
        for (Week week : firstWeek) {
            subjects.add(week.getSubject());
        }
        return subjects;
    }

    @NonNull
    private List<String> secondWeekSubjects() {
        List<String> subjects = new ArrayList<>();
        for (Week week : secondWeek) {
            subjects.add(week.getSubject());
        }
        return subjects;
    }

    private static void collectSubgroups(@NonNull List<String> subjects, @NonNull List<String> target) {
        for (String subject : subjects) {
            String subgroup = extractSubgroup(subject);
            if (subgroup != null && !containsIgnoreCase(target, subgroup)) {
                target.add(subgroup);
            }
        }
    }

    @NonNull
    public SibsuSchedule filterSubgroup(@NonNull String selectedSubgroup) {
        String selected = selectedSubgroup.trim();
        if (selected.isEmpty()) {
            return this;
        }

        List<Week> filteredFirst = new ArrayList<>();
        List<Week> filteredSecond = new ArrayList<>();
        List<Exam> filteredSession = new ArrayList<>();

        for (Week week : firstWeek) {
            if (subgroupMatches(week.getSubject(), selected)) {
                filteredFirst.add(week);
            }
        }
        for (Week week : secondWeek) {
            if (subgroupMatches(week.getSubject(), selected)) {
                filteredSecond.add(week);
            }
        }
        for (Exam exam : session) {
            if (subgroupMatches(exam.getSubject(), selected)) {
                filteredSession.add(exam);
            }
        }
        return new SibsuSchedule(filteredFirst, filteredSecond, filteredSession, teacherSchedule);
    }

    private static boolean subgroupMatches(@NonNull String subject, @NonNull String selectedSubgroup) {
        String subgroup = extractSubgroup(subject);
        return subgroup == null || subgroup.equalsIgnoreCase(selectedSubgroup);
    }

    private static String extractSubgroup(@NonNull String subject) {
        if (subject.isEmpty()) {
            return null;
        }
        Matcher matcher = BRACKETED_TAG.matcher(subject);
        while (matcher.find()) {
            String value = matcher.group(1).trim();
            if (value.toLowerCase(Locale.ROOT).contains("подгруппа")) {
                return value;
            }
        }
        return null;
    }

    private static boolean containsIgnoreCase(@NonNull List<String> values, @NonNull String value) {
        for (String existing : values) {
            if (existing.equalsIgnoreCase(value)) {
                return true;
            }
        }
        return false;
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
