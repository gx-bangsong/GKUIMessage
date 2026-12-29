package com.android.messaging.ui.conversationlist;

import android.database.Cursor;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateFormat;
import android.view.MenuItem;
import android.widget.ArrayAdapter;
import android.widget.ListView;

import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;

import com.android.messaging.R;
import com.android.messaging.datamodel.DataModel;
import com.android.messaging.datamodel.DatabaseWrapper;
import com.android.messaging.datamodel.action.MarkAsReadAction;

import java.util.ArrayList;
import java.util.List;

/**
 * Read-only merged view of every service-number conversation that belongs to one company.
 * Messages from all conversations in the group are shown newest first.
 */
public class CompanyMessagesActivity extends AppCompatActivity {
    public static final String EXTRA_COMPANY_GROUP = "company_group";

    private final List<String> mLabels = new ArrayList<>();
    private ArrayAdapter<String> mAdapter;
    private String mCompanyGroup;

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mCompanyGroup = getIntent().getStringExtra(EXTRA_COMPANY_GROUP);
        if (mCompanyGroup == null) {
            finish();
            return;
        }
        final ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setTitle(mCompanyGroup);
            actionBar.setDisplayHomeAsUpEnabled(true);
        }
        mAdapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, mLabels);
        final ListView listView = new ListView(this);
        listView.setAdapter(mAdapter);
        setContentView(listView);
        reload();
    }

    @Override
    public boolean onOptionsItemSelected(final MenuItem menuItem) {
        if (menuItem.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(menuItem);
    }

    private void reload() {
        new Thread(() -> {
            markGroupRead();
            final List<String> rows = queryRows();
            new Handler(Looper.getMainLooper()).post(() -> {
                mLabels.clear();
                mLabels.addAll(rows);
                mAdapter.notifyDataSetChanged();
            });
        }).start();
    }

    private void markGroupRead() {
        final DatabaseWrapper db = DataModel.get().getDatabase();
        final List<String> ids = new ArrayList<>();
        try (Cursor c = db.rawQuery("SELECT _id FROM conversations WHERE company_group = ? AND trashed_at = 0",
                new String[] { mCompanyGroup })) {
            while (c.moveToNext()) {
                ids.add(c.getString(0));
            }
        }
        for (final String id : ids) {
            MarkAsReadAction.markAsRead(id);
        }
    }

    private List<String> queryRows() {
        final List<String> rows = new ArrayList<>();
        final DatabaseWrapper db = DataModel.get().getDatabase();
        final String sql = "SELECT m.received_timestamp, c.name, "
                + "(SELECT GROUP_CONCAT(p.text, '') FROM parts p "
                + "WHERE p.message_id = m._id AND p.content_type = 'text/plain') AS body "
                + "FROM messages m JOIN conversations c ON c._id = m.conversation_id "
                + "WHERE c.company_group = ? AND c.trashed_at = 0 AND m.trashed_at = 0 "
                + "ORDER BY m.received_timestamp DESC LIMIT 500";
        try (Cursor c = db.rawQuery(sql, new String[] { mCompanyGroup })) {
            while (c.moveToNext()) {
                final long ts = c.getLong(0);
                final String name = c.getString(1);
                final String body = c.getString(2);
                final String time = DateFormat.format("yyyy-MM-dd HH:mm", ts).toString();
                rows.add(time + "  " + (name == null ? "" : name) + "\n"
                        + (body == null ? "" : body));
            }
        }
        return rows;
    }
}