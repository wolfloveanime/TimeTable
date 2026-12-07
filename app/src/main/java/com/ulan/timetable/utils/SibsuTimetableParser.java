package com.ulan.timetable.utils;

import androidx.annotation.NonNull;

import com.ulan.timetable.fragments.WeekdayFragment;
import com.ulan.timetable.model.Exam;
import com.ulan.timetable.model.SibsuSchedule;
import com.ulan.timetable.model.Week;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parser for schedules rendered by the SibSU Odoo timetable website.
 * Supports group schedules, teacher schedules, two-week cycles, subgroups,
 * session schedules and, when rendered by the source, additional consultations.
 */
public final class SibsuTimetableParser {
    private static final Pattern TIME_RANGE = Pattern.compile(
            "(\\d{1,2}:\\d{2})\\s*-\\s*(\\d{1,2}:\\d{2})");
    private static final Pattern SINGLE_TIME = Pattern.compile("(\\d{1,2}:\\d{2})");
    private static final Pattern LESSON_TYPE = Pattern.compile("\\(([^()]+)\\)");
    private static final Pattern SESSION_DATE = Pattern.compile("(\\d{1,2})\\.(\\d{1,2})\\.(\\d{4})");
    private static final int DEFAULT_COLOR = 0xFF2196F3;

    private static final Map<String, String> FRAGMENTS = new LinkedHashMap<>();

    static {
        FRAGMENTS.put("monday", WeekdayFragment.KEY_MONDAY_FRAGMENT);
        FRAGMENTS.put("tuesday", WeekdayFragment.KEY_TUESDAY_FRAGMENT);
        FRAGMENTS.put("wednesday", WeekdayFragment.KEY_WEDNESDAY_FRAGMENT);
        FRAGMENTS.put("thursday", WeekdayFragment.KEY_THURSDAY_FRAGMENT);
        FRAGMENTS.put("friday", WeekdayFragment.KEY_FRIDAY_FRAGMENT);
        FRAGMENTS.put("saturday", WeekdayFragment.KEY_SATURDAY_FRAGMENT);
        FRAGMENTS.put("sunday", WeekdayFragment.KEY_SUNDAY_FRAGMENT);
    }

    private SibsuTimetableParser() {
    }

    @NonNull
    public static SibsuSchedule parse(@NonNull String html) {
        Document document = Jsoup.parse(html);
        List<Week> firstWeek = new ArrayList<>();
        List<Week> secondWeek = new ArrayList<>();
        List<Exam> session = new ArrayList<>();

        List<Element> weekRoots = document.select("div.tab-pane[id^=week_]");
        if (weekRoots.isEmpty()) {
            throw new IllegalArgumentException("SibSU schedule does not contain weekly tables");
        }

        for (Element weekRoot : weekRoots) {
            String weekId = weekRoot.id();
            List<Week> target;
            if (weekId.startsWith("week_1_")) {
                target = firstWeek;
            } else if (weekId.startsWith("week_2_")) {
                target = secondWeek;
            } else {
                continue;
            }
            parseWeek(weekRoot, target);
        }

        Element sessionRoot = document.selectFirst("#session_tab");
        if (sessionRoot != null) {
            parseSessionRoot(sessionRoot, session, null);
        }
        Element consultationRoot = document.selectFirst("#consultation_tab");
        if (consultationRoot != null) {
            parseSessionRoot(consultationRoot, session, "Консультация");
        }

        return new SibsuSchedule(firstWeek, secondWeek, session);
    }

    private static void parseWeek(@NonNull Element weekRoot, @NonNull List<Week> target) {
        for (Element day : weekRoot.select("div.day")) {
            String fragment = fragmentForDay(day);
            if (fragment == null) {
                continue;
            }

            for (Element line : day.select("div.line")) {
                Element timeElement = line.selectFirst(".time .hidden-xs");
                if (timeElement == null) {
                    continue;
                }

                Matcher timeMatcher = TIME_RANGE.matcher(timeElement.text());
                if (!timeMatcher.find()) {
                    continue;
                }

                String fromTime;
                String toTime;
                try {
                    fromTime = normalizeTime(timeMatcher.group(1));
                    toTime = normalizeTime(timeMatcher.group(2));
                } catch (IllegalArgumentException ignored) {
                    continue;
                }

                for (Element block : disciplinesForLine(line)) {
                    Element subjectElement = block.selectFirst(".name");
                    if (subjectElement == null) {
                        continue;
                    }

                    String subject = subjectElement.text().trim();
                    if (subject.isEmpty()) {
                        continue;
                    }

                    Week week = new Week();
                    week.setSubject(formattedSubject(block, subject));
                    week.setFragment(fragment);
                    week.setTeacher(extractTeachers(block));
                    week.setRoom(extractRoom(block));
                    week.setFromTime(fromTime);
                    week.setToTime(toTime);
                    week.setColor(DEFAULT_COLOR);
                    target.add(week);
                }
            }
        }
    }

    private static void parseSessionRoot(@NonNull Element root, @NonNull List<Exam> target, String eventKind) {
        for (Element day : root.select("div.day")) {
            Element headerName = day.selectFirst(".header .name");
            if (headerName == null) {
                continue;
            }

            Matcher dateMatcher = SESSION_DATE.matcher(headerName.text());
            if (!dateMatcher.find()) {
                continue;
            }
            String date = sessionDate(dateMatcher);

            for (Element line : day.select("div.line")) {
                Element timeElement = line.selectFirst(".time");
                if (timeElement == null) {
                    continue;
                }

                Matcher timeMatcher = SINGLE_TIME.matcher(timeElement.text());
                if (!timeMatcher.find()) {
                    continue;
                }

                String time;
                try {
                    time = normalizeTime(timeMatcher.group(1));
                } catch (IllegalArgumentException ignored) {
                    continue;
                }

                for (Element block : disciplinesForLine(line)) {
                    Element subjectElement = block.selectFirst(".name");
                    if (subjectElement == null) {
                        continue;
                    }
                    String subject = subjectElement.text().trim();
                    if (subject.isEmpty()) {
                        continue;
                    }

                    String formattedSubject = formattedSubject(block, subject);
                    if (eventKind != null && !formattedSubject.contains(eventKind)) {
                        formattedSubject = formattedSubject + " [" + eventKind + "]";
                    }

                    Exam exam = new Exam();
                    exam.setSubject(formattedSubject);
                    exam.setTeacher(extractTeachers(block));
                    exam.setRoom(extractRoom(block));
                    exam.setDate(date);
                    exam.setTime(time);
                    exam.setColor(DEFAULT_COLOR);
                    target.add(exam);
                }
            }
        }
    }

    @NonNull
    private static List<Element> disciplinesForLine(@NonNull Element line) {
        List<Element> disciplines = new ArrayList<>(line.select(".discipline [class*=col-md-]"));
        if (disciplines.isEmpty()) {
            Element discipline = line.selectFirst(".discipline");
            if (discipline != null) {
                disciplines.add(discipline);
            }
        }
        return disciplines;
    }

    @NonNull
    private static String formattedSubject(@NonNull Element block, @NonNull String subject) {
        String result = subject;
        String lessonType = "";
        Element subjectElement = block.selectFirst(".name");
        Element subjectItem = subjectElement == null ? null : subjectElement.parent();
        String typeSource = subjectItem == null ? block.ownText() : subjectItem.ownText();
        Matcher typeMatcher = LESSON_TYPE.matcher(typeSource);
        if (typeMatcher.find()) {
            lessonType = typeMatcher.group(1).trim();
        }
        if (!lessonType.isEmpty()) {
            result = result + " (" + lessonType + ")";
        }

        Element subgroupElement = block.selectFirst(".num_pdgrp");
        if (subgroupElement != null) {
            String subgroup = subgroupElement.text().trim();
            if (!subgroup.isEmpty()) {
                result = result + " [" + subgroup + "]";
            }
        }
        return result;
    }

    @NonNull
    private static String sessionDate(@NonNull Matcher matcher) {
        String day = padDatePart(matcher.group(1));
        String month = padDatePart(matcher.group(2));
        String year = matcher.group(3);
        return year + "-" + month + "-" + day;
    }

    @NonNull
    private static String padDatePart(@NonNull String value) {
        return value.length() == 1 ? "0" + value : value;
    }

    private static String fragmentForDay(@NonNull Element day) {
        for (Map.Entry<String, String> entry : FRAGMENTS.entrySet()) {
            if (day.hasClass(entry.getKey())) {
                return entry.getValue();
            }
        }
        return null;
    }

    @NonNull
    private static String extractTeachers(@NonNull Element block) {
        List<String> participants = new ArrayList<>();
        for (Element teacher : block.select("a[href*=/timetable/professor/]")) {
            addUnique(participants, teacher.text().trim());
        }

        // Teacher schedules use `fa-group` + `/timetable/group/...` instead of professor links.
        if (participants.isEmpty()) {
            for (Element group : block.select("a[href*=/timetable/group/]")) {
                addUnique(participants, group.text().trim());
            }
        }

        if (participants.isEmpty()) {
            for (Element item : block.select("li")) {
                if (item.selectFirst(".fa-user") == null) {
                    continue;
                }
                String name = item.text().trim();
                if (!name.isEmpty()) {
                    participants.add(name);
                    break;
                }
            }
        }

        StringBuilder result = new StringBuilder();
        for (String participant : participants) {
            if (result.length() > 0) {
                result.append(", ");
            }
            result.append(participant);
        }
        return result.toString();
    }

    private static void addUnique(@NonNull List<String> values, @NonNull String value) {
        if (!value.isEmpty() && !values.contains(value)) {
            values.add(value);
        }
    }

    @NonNull
    private static String extractRoom(@NonNull Element block) {
        Element room = block.selectFirst("a[href=#]");
        if (room == null) {
            Element compass = block.selectFirst(".fa-compass");
            if (compass != null) {
                Element sibling = compass.nextElementSibling();
                if (sibling != null) {
                    room = sibling;
                }
            }
        }
        return room == null ? "" : room.text().trim();
    }

    @NonNull
    private static String normalizeTime(@NonNull String value) {
        String[] parts = value.split(":");
        if (parts.length != 2) {
            throw new IllegalArgumentException(value);
        }

        int hour;
        int minute;
        try {
            hour = Integer.parseInt(parts[0]);
            minute = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(value, e);
        }
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
            throw new IllegalArgumentException(value);
        }
        return String.format(java.util.Locale.ROOT, "%02d:%02d", hour, minute);
    }
}
