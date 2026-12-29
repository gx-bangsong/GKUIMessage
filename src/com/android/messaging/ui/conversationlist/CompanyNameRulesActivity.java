package com.android.messaging.ui.conversationlist;

import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Toast;

import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.android.messaging.R;
import com.android.messaging.companyname.CompanyNameRule;
import com.android.messaging.companyname.CompanyNameRules;

import java.util.ArrayList;
import java.util.List;

/** Lists company-name rules. Built-in rules are editable but cannot be deleted. */
public class CompanyNameRulesActivity extends AppCompatActivity {
    private static final int MENU_ADD = 1;
    private static final int MAX_PRIORITY = 9999;

    private final List<CompanyNameRule> mRules = new ArrayList<>();
    private final List<String> mLabels = new ArrayList<>();
    private ArrayAdapter<String> mAdapter;

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setTitle(R.string.company_name_rules_title);
            actionBar.setDisplayHomeAsUpEnabled(true);
        }
        mAdapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, mLabels);
        final ListView listView = new ListView(this);
        listView.setAdapter(mAdapter);
        listView.setOnItemClickListener((parent, view, position, id) -> {
            if (position < mRules.size()) {
                showEditor(mRules.get(position));
            }
        });
        setContentView(listView);
    }

    @Override
    public boolean onCreateOptionsMenu(final android.view.Menu menu) {
        menu.add(0, MENU_ADD, 0, R.string.company_name_rule_add)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(final MenuItem menuItem) {
        if (menuItem.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        if (menuItem.getItemId() == MENU_ADD) {
            showEditor(null);
            return true;
        }
        return super.onOptionsItemSelected(menuItem);
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
    }

    private void reload() {
        mRules.clear();
        mLabels.clear();
        for (final CompanyNameRule rule : CompanyNameRules.getAllRules(this)) {
            mRules.add(rule);
            mLabels.add(rule.pattern + "  [" + rule.priority + "]"
                    + (rule.enabled ? "" : "  " + getString(R.string.company_name_rule_off)));
        }
        mAdapter.notifyDataSetChanged();
    }

    /** Opens the editor. A null rule means a new custom rule. */
    private void showEditor(final CompanyNameRule original) {
        final int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        final LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, 0, pad, 0);

        final EditText pattern = new EditText(this);
        pattern.setHint(R.string.company_name_rule_pattern);
        pattern.setText(original == null ? "" : original.pattern);
        container.addView(pattern);

        final EditText priority = new EditText(this);
        priority.setHint(R.string.company_name_rule_priority);
        priority.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        priority.setText(String.valueOf(original == null ? 100 : original.priority));
        container.addView(priority);

        final CheckBox enabled = new CheckBox(this);
        enabled.setText(R.string.company_name_rule_enabled);
        enabled.setChecked(original == null || original.enabled);
        container.addView(enabled);

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(original == null ? R.string.company_name_rule_new
                        : R.string.company_name_rule_edit)
                .setView(container)
                .setPositiveButton(R.string.company_name_rule_save, null)
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        if (original != null && !original.builtIn) {
            dialog.setButton(AlertDialog.BUTTON_NEUTRAL,
                    getString(R.string.company_name_rule_delete), (d, w) -> {
                        final List<CompanyNameRule> custom = CompanyNameRules.loadCustom(this);
                        custom.removeIf(r -> r.id.equals(original.id));
                        CompanyNameRules.saveCustom(this, custom);
                        reload();
                    });
        }
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    final String text = pattern.getText().toString();
                    final int value = parsePriority(priority.getText().toString());
                    if (!CompanyNameRule.isValid(text) || value < 0) {
                        Toast.makeText(this, R.string.company_name_rule_invalid,
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    save(original, text, value, enabled.isChecked());
                    dialog.dismiss();
                }));
        dialog.show();
    }

    private void save(final CompanyNameRule original, final String pattern, final int priority,
            final boolean enabled) {
        if (original != null && original.builtIn) {
            CompanyNameRules.saveBuiltInOverride(this,
                    new CompanyNameRule(original.id, pattern, priority, enabled, true));
        } else {
            final String id = original == null ? "custom_" + System.currentTimeMillis()
                    : original.id;
            final List<CompanyNameRule> custom = CompanyNameRules.loadCustom(this);
            custom.removeIf(r -> r.id.equals(id));
            custom.add(new CompanyNameRule(id, pattern, priority, enabled, false));
            CompanyNameRules.saveCustom(this, custom);
        }
        reload();
    }

    /** Returns the priority, or -1 when it is not a number in range. */
    private static int parsePriority(final String text) {
        try {
            final int v = Integer.parseInt(text.trim());
            return v >= 0 && v <= MAX_PRIORITY ? v : -1;
        } catch (final NumberFormatException e) {
            return -1;
        }
    }
}