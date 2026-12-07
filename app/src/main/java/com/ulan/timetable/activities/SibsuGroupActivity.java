package com.ulan.timetable.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.afollestad.materialdialogs.MaterialDialog;
import com.ulan.timetable.R;
import com.ulan.timetable.model.SibsuGroup;
import com.ulan.timetable.model.SibsuSchedule;
import com.ulan.timetable.utils.DbHelper;
import com.ulan.timetable.utils.NotificationUtil;
import com.ulan.timetable.utils.SibsuTimetableClient;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Select a SibSU group and replace the current schedule with its two-week timetable. */
public class SibsuGroupActivity extends AppCompatActivity {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final AtomicInteger requestSerial = new AtomicInteger();

    private EditText queryView;
    private Button searchButton;
    private ProgressBar progressView;
    private TextView statusView;
    private ListView groupsView;
    private ArrayAdapter<SibsuGroup> groupsAdapter;
    private volatile boolean destroyed;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sibsu_group);
        setTitle(R.string.sibsu_import_title);

        queryView = findViewById(R.id.sibsu_query);
        searchButton = findViewById(R.id.sibsu_search);
        progressView = findViewById(R.id.sibsu_progress);
        statusView = findViewById(R.id.sibsu_status);
        groupsView = findViewById(R.id.sibsu_groups);

        groupsAdapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<SibsuGroup>());
        groupsView.setAdapter(groupsAdapter);
        groupsView.setOnItemClickListener((parent, view, position, id) -> {
            SibsuGroup group = groupsAdapter.getItem(position);
            if (group != null) {
                confirmAndImport(group);
            }
        });

        searchButton.setOnClickListener(v -> searchGroups());
        queryView.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                searchGroups();
                return true;
            }
            return false;
        });
    }

    private void searchGroups() {
        final int request = requestSerial.incrementAndGet();
        final String query = queryView.getText().toString();
        setBusy(true, getString(R.string.sibsu_searching));
        groupsAdapter.clear();

        executor.execute(() -> {
            List<SibsuGroup> groups;
            String error = null;
            try {
                SibsuTimetableClient client = new SibsuTimetableClient();
                groups = client.searchGroups(query);
            } catch (Exception e) {
                groups = new ArrayList<>();
                error = errorMessage(e);
            }

            final List<SibsuGroup> result = groups;
            final String failure = error;
            runOnUiThread(() -> {
                if (destroyed || request != requestSerial.get()) {
                    return;
                }
                setBusy(false, "");
                groupsAdapter.clear();
                groupsAdapter.addAll(result);
                groupsAdapter.notifyDataSetChanged();
                if (failure != null) {
                    setStatus(getString(R.string.sibsu_error, failure));
                } else if (result.isEmpty()) {
                    setStatus(getString(R.string.sibsu_no_groups));
                } else {
                    setStatus(getString(R.string.sibsu_choose_group, result.size()));
                }
            });
        });
    }

    private void confirmAndImport(@NonNull SibsuGroup group) {
        new MaterialDialog.Builder(this)
                .title(group.getName())
                .content(getString(R.string.sibsu_replace_schedule_confirm))
                .positiveText(R.string.yes)
                .negativeText(R.string.no)
                .onPositive((dialog, which) -> importGroup(group))
                .onNegative((dialog, which) -> dialog.dismiss())
                .show();
    }

    private void importGroup(@NonNull SibsuGroup group) {
        final int request = requestSerial.incrementAndGet();
        setBusy(true, getString(R.string.sibsu_importing, group.getName()));

        executor.execute(() -> {
            String error = null;
            int lessonCount = 0;
            try {
                SibsuTimetableClient client = new SibsuTimetableClient();
                SibsuSchedule schedule = client.fetchSchedule(group);
                lessonCount = schedule.getTotalEntryCount();
                if (lessonCount == 0) {
                    throw new IllegalStateException("No schedule entries found for " + group.getName());
                }

                // No schedule rows are written until the complete remote schedule has been parsed.
                DbHelper dbHelper = new DbHelper(getApplicationContext());
                dbHelper.replaceSchedule(schedule.getFirstWeek(), schedule.getSecondWeek(), schedule.getSession());
            } catch (Exception e) {
                error = errorMessage(e);
            }

            final int importedLessons = lessonCount;
            final String failure = error;
            runOnUiThread(() -> {
                if (destroyed || request != requestSerial.get()) {
                    return;
                }
                setBusy(false, "");
                if (failure != null) {
                    setStatus(getString(R.string.sibsu_error, failure));
                    Toast.makeText(this, R.string.sibsu_import_failed, Toast.LENGTH_LONG).show();
                    return;
                }

                NotificationUtil.sendNotificationCurrentLesson(this, false);
                setStatus(getString(R.string.sibsu_imported, group.getName(), importedLessons));
                Toast.makeText(this, R.string.sibsu_imported_short, Toast.LENGTH_SHORT).show();
                restartMainActivity();
            });
        });
    }

    private void restartMainActivity() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
        finish();
    }

    private void setBusy(boolean busy, @NonNull String status) {
        searchButton.setEnabled(!busy);
        groupsView.setEnabled(!busy);
        progressView.setVisibility(busy ? View.VISIBLE : View.GONE);
        setStatus(status.isEmpty() ? getString(R.string.sibsu_replace_notice) : status);
    }

    private void setStatus(@NonNull String status) {
        statusView.setText(status);
    }

    @NonNull
    private static String errorMessage(@NonNull Exception e) {
        String message = e.getMessage();
        return message == null || message.trim().isEmpty() ? e.getClass().getSimpleName() : message;
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        requestSerial.incrementAndGet();
        executor.shutdownNow();
        super.onDestroy();
    }
}
