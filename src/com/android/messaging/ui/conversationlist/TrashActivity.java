package com.android.messaging.ui.conversationlist;

import android.database.Cursor;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.Toast;

import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.android.messaging.R;
import com.android.messaging.datamodel.DataModel;
import com.android.messaging.datamodel.MessagingContentProvider;
import android.database.ContentObserver;
import com.android.messaging.datamodel.DatabaseWrapper;
import com.android.messaging.datamodel.action.DeleteConversationAction;
import com.android.messaging.datamodel.action.DeleteMessageAction;
import com.android.messaging.datamodel.action.UpdateConversationTrashStatusAction;
import com.android.messaging.datamodel.action.UpdateMessageTrashStatusAction;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Recycle bin: lists trashed conversations and single messages. Items older than 30 days are
 * permanently deleted whenever this screen is opened.
 */
public class TrashActivity extends AppCompatActivity {
    private static final long RETENTION_MILLIS = TimeUnit.DAYS.toMillis(30);
    private static final int MENU_EMPTY_ALL = 1;

    private static final class TrashItem {
        final String id;
        final boolean isConversation;
        final String title;
        final long trashedAt;

        TrashItem(final String id, final boolean isConversation, final String title,
                final long trashedAt) {
            this.id = id;
            this.isConversation = isConversation;
            this.title = title;
            this.trashedAt = trashedAt;
        }
    }

    private final List<TrashItem> mItems = new ArrayList<>();
    private final List<String> mLabels = new ArrayList<>();
    private ArrayAdapter<String> mAdapter;
    private final ContentObserver mObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override
        public void onChange(final boolean selfChange) {
            reload();
        }
    };

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setTitle(R.string.trash_activity_title);
            actionBar.setDisplayHomeAsUpEnabled(true);
        }
        mAdapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, mLabels);
        final ListView listView = new ListView(this);
        listView.setAdapter(mAdapter);
        listView.setOnItemClickListener((parent, view, position, id) -> {
            if (position < mItems.size()) {
                showItemActions(mItems.get(position));
            }
        });
        setContentView(listView);
        reload();
    }

    @Override
    public boolean onCreateOptionsMenu(final Menu menu) {
        menu.add(0, MENU_EMPTY_ALL, 0, R.string.trash_empty_all)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(final MenuItem menuItem) {
        if (menuItem.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        if (menuItem.getItemId() == MENU_EMPTY_ALL) {
            confirmEmptyAll();
            return true;
        }
        return super.onOptionsItemSelected(menuItem);
    }

    @Override
    protected void onStart() {
        super.onStart();
        getContentResolver().registerContentObserver(MessagingContentProvider.CONVERSATIONS_URI, true, mObserver);
        getContentResolver().registerContentObserver(MessagingContentProvider.CONVERSATION_MESSAGES_URI, true, mObserver);
    }

    @Override
    protected void onStop() {
        getContentResolver().unregisterContentObserver(mObserver);
        super.onStop();
    }

    /** Purges expired items on a worker thread, then refreshes the list on the UI thread. */
    private void reload() {
        new Thread(() -> {
            final long cutoff = System.currentTimeMillis() - RETENTION_MILLIS;
            final List<TrashItem> visible = new ArrayList<>();
            for (final TrashItem item : queryItems()) {
                if (item.trashedAt < cutoff) {
                    deletePermanently(item);
                } else {
                    visible.add(item);
                }
            }
            runOnUiThread(() -> showItems(visible));
        }).start();
    }

    private List<TrashItem> queryItems() {
        final List<TrashItem> items = new ArrayList<>();
        final DatabaseWrapper db = DataModel.get().getDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT _id, name, trashed_at FROM conversations WHERE trashed_at > 0",
                new String[0])) {
            while (c.moveToNext()) {
                items.add(new TrashItem(c.getString(0), true, c.getString(1), c.getLong(2)));
            }
        }
        // Single messages whose conversation is not itself in the bin.
        try (Cursor c = db.rawQuery(
                "SELECT m._id, m.trashed_at, c.name, MAX(p.text) FROM messages m"
                        + " LEFT JOIN conversations c ON c._id = m.conversation_id"
                        + " LEFT JOIN parts p ON p.message_id = m._id"
                        + " WHERE m.trashed_at > 0 AND m.conversation_id NOT IN"
                        + " (SELECT _id FROM conversations WHERE trashed_at > 0)"
                        + " GROUP BY m._id",
                new String[0])) {
            while (c.moveToNext()) {
                final String text = c.getString(3);
                final String title = (text == null || text.isEmpty()) ? c.getString(2) : text;
                items.add(new TrashItem(c.getString(0), false, title, c.getLong(1)));
            }
        }
        Collections.sort(items, (a, b) -> Long.compare(b.trashedAt, a.trashedAt));
        return items;
    }

    private void showItems(final List<TrashItem> visible) {
        mItems.clear();
        mItems.addAll(visible);
        mLabels.clear();
        if (visible.isEmpty()) {
            mLabels.add(getString(R.string.trash_empty));
        }
        for (final TrashItem item : visible) {
            mLabels.add(formatLabel(item));
        }
        mAdapter.notifyDataSetChanged();
    }

    private String formatLabel(final TrashItem item) {
        final long left = item.trashedAt + RETENTION_MILLIS - System.currentTimeMillis();
        final long days = Math.max(0L, (left + TimeUnit.DAYS.toMillis(1) - 1)
                / TimeUnit.DAYS.toMillis(1));
        final String title = item.title == null ? getString(R.string.trash_unnamed) : item.title;
        final String prefix = item.isConversation
                ? getString(R.string.trash_item_conversation) + ": " : "";
        return prefix + title + " · " + getString(R.string.trash_days_left, days);
    }

    private void showItemActions(final TrashItem item) {
        final CharSequence[] options = {
                getString(R.string.trash_restore),
                getString(R.string.trash_delete_forever)
        };
        new AlertDialog.Builder(this)
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        restore(item);
                    } else {
                        confirmDeleteForever(item);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void restore(final TrashItem item) {
        if (item.isConversation) {
            UpdateConversationTrashStatusAction.restoreConversation(item.id);
        } else {
            UpdateMessageTrashStatusAction.restoreMessage(item.id);
        }
        Toast.makeText(this, R.string.trash_restored_toast, Toast.LENGTH_SHORT).show();
        
    }

    private void confirmDeleteForever(final TrashItem item) {
        new AlertDialog.Builder(this)
                .setMessage(R.string.trash_delete_forever_confirm)
                .setPositiveButton(R.string.trash_delete_forever, (dialog, which) -> {
                    new Thread(() -> deletePermanently(item)).start();
                    
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void confirmEmptyAll() {
        new AlertDialog.Builder(this)
                .setMessage(R.string.trash_empty_all_confirm)
                .setPositiveButton(R.string.trash_empty_all, (dialog, which) -> {
                    final List<TrashItem> all = new ArrayList<>(mItems);
                    new Thread(() -> {
                        for (final TrashItem item : all) {
                            deletePermanently(item);
                        }
                    }).start();
                    
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static void deletePermanently(final TrashItem item) {
        if (item.isConversation) {
            DeleteConversationAction.deleteConversation(item.id, System.currentTimeMillis());
        } else {
            DeleteMessageAction.deleteMessage(item.id);
        }
    }
}