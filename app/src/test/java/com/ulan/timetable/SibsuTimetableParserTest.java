package com.ulan.timetable;

import com.ulan.timetable.model.Exam;
import com.ulan.timetable.model.SibsuSchedule;
import com.ulan.timetable.model.Week;
import com.ulan.timetable.utils.SibsuTimetableParser;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class SibsuTimetableParserTest {
    @Test
    public void parsesSibsuTwoWeekScheduleFixture() throws Exception {
        SibsuSchedule schedule = SibsuTimetableParser.parse(readResource("sibsu_group_schedule.html"));

        assertFalse(schedule.getFirstWeek().isEmpty());
        assertFalse(schedule.getSecondWeek().isEmpty());
        assertTrue(schedule.getLessonCount() >= 20);

        Week first = schedule.getFirstWeek().get(0);
        assertEquals("Monday", first.getFragment());
        assertEquals("15:10", first.getFromTime());
        assertEquals("16:40", first.getToTime());
        assertTrue(first.getSubject().contains("(Практика)"));
        assertFalse(first.getTeacher().isEmpty());
        assertFalse(first.getRoom().isEmpty());
    }

    @Test
    public void parsesSubgroupsAndSessionScheduleFromProvidedGroup() throws Exception {
        SibsuSchedule schedule = SibsuTimetableParser.parse(readResource("sibsu_group_14313.html"));

        List<Week> regular = new ArrayList<>();
        regular.addAll(schedule.getFirstWeek());
        regular.addAll(schedule.getSecondWeek());

        assertHasSubjectContaining(regular, "1 подгруппа");
        assertHasSubjectContaining(regular, "2 подгруппа");
        assertHasSubjectContaining(regular, "* подгруппа");
        assertHasSubjectContaining(regular,
                "ТЕХНОЛОГИЯ ПРОГРАММИРОВАНИЯ (Лабораторная работа) [* подгруппа]");

        assertFalse(schedule.getSession().isEmpty());
        Exam firstSession = schedule.getSession().get(0);
        assertEquals("2027-01-12", firstSession.getDate());
        assertEquals("09:00", firstSession.getTime());
        assertTrue(firstSession.getSubject().contains("МАТЕМАТИЧЕСКИЙ АНАЛИЗ (Экзамен)"));

        assertHasExam(schedule, "2027-01-15", "ФИЗИКА (Экзамен)");
        Exam firstSubgroupSession = findExam(schedule, "2027-01-18",
                "ИНОСТРАННЫЙ ЯЗЫК (Экзамен) [1 подгруппа]");
        Exam secondSubgroupSession = findExam(schedule, "2027-01-18",
                "ИНОСТРАННЫЙ ЯЗЫК (Экзамен) [2 подгруппа]");
        assertTrue(firstSubgroupSession.getTeacher().contains("Маслова О. В."));
        assertTrue(secondSubgroupSession.getTeacher().contains("Стрекалёва Т. В."));
    }

    @Test
    public void parsesTeacherScheduleAndGroups() throws Exception {
        SibsuSchedule schedule = SibsuTimetableParser.parse(readResource("sibsu_professor_1369.html"));

        assertFalse(schedule.getFirstWeek().isEmpty());
        assertFalse(schedule.getSecondWeek().isEmpty());

        List<Week> regular = new ArrayList<>();
        regular.addAll(schedule.getFirstWeek());
        regular.addAll(schedule.getSecondWeek());
        Week lesson = null;
        for (Week candidate : regular) {
            if (candidate.getSubject().startsWith("ПРОФЕССИОНАЛЬНО-ПРИКЛАДНАЯ ФИЗИЧЕСКАЯ КУЛЬТУРА")) {
                lesson = candidate;
                break;
            }
        }
        assertNotNull(lesson);
        assertTrue(lesson.getTeacher().contains("БИА25-01"));
        assertFalse(lesson.getRoom().isEmpty());
        assertHasTeacherContaining(regular, "БСУ24-01");
    }


    @Test
    public void filtersScheduleBySelectedSubgroupWithoutDroppingCommonLessons() throws Exception {
        SibsuSchedule schedule = SibsuTimetableParser.parse(readResource("sibsu_group_14313.html"));
        List<String> subgroups = schedule.getSubgroups();
        assertTrue(subgroups.contains("1 подгруппа"));
        assertTrue(subgroups.contains("2 подгруппа"));
        assertTrue(subgroups.contains("* подгруппа"));

        SibsuSchedule firstSubgroup = schedule.filterSubgroup("1 подгруппа");
        assertTrue(firstSubgroup.getTotalEntryCount() > 0);
        assertTrue(firstSubgroup.getTotalEntryCount() < schedule.getTotalEntryCount());
        List<String> remainingSubgroups = firstSubgroup.getSubgroups();
        assertTrue(remainingSubgroups.contains("1 подгруппа"));
        assertFalse(remainingSubgroups.contains("2 подгруппа"));
        assertFalse(remainingSubgroups.contains("* подгруппа"));
    }

    private static void assertHasSubjectContaining(List<Week> weeks, String value) {
        for (Week week : weeks) {
            if (week.getSubject().contains(value)) {
                return;
            }
        }
        fail("No subject containing: " + value);
    }

    private static void assertHasTeacherContaining(List<Week> weeks, String value) {
        for (Week week : weeks) {
            if (week.getTeacher().contains(value)) {
                return;
            }
        }
        fail("No teacher/group containing: " + value);
    }

    private static void assertHasExam(SibsuSchedule schedule, String date, String subject) {
        for (Exam exam : schedule.getSession()) {
            if (date.equals(exam.getDate()) && exam.getSubject().contains(subject)) {
                return;
            }
        }
        fail("No session entry for " + date + ": " + subject);
    }

    private static Exam findExam(SibsuSchedule schedule, String date, String subject) {
        for (Exam exam : schedule.getSession()) {
            if (date.equals(exam.getDate()) && exam.getSubject().contains(subject)) {
                return exam;
            }
        }
        throw new AssertionError("No session entry for date " + date + ": " + subject);
    }

    private static String readResource(String name) throws Exception {
        InputStream input = SibsuTimetableParserTest.class.getClassLoader().getResourceAsStream(name);
        assertNotNull(input);
        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            input.close();
        }
    }
}
