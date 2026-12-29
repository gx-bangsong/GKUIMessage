/* Copyright (C) 2026 SPDX-License-Identifier: Apache-2.0 */
package com.android.messaging.ui.card;

import android.content.Context;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBar;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.android.messaging.R;
import com.android.messaging.card.CardType;
import com.android.messaging.card.SmsCard;
import com.android.messaging.card.SmsCardRepository;
import com.android.messaging.ui.BugleActionBarActivity;
import com.android.messaging.util.ThreadUtil;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Read-only local card cache history; raw SMS bodies are deliberately not displayed here. */
public final class SmsCardHistoryActivity extends BugleActionBarActivity {
    private final ExecutorService mWorker = Executors.newSingleThreadExecutor();
    private HistoryAdapter mAdapter;
    private View mEmpty;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        final ActionBar bar = getSupportActionBar();
        if (bar != null) {
            bar.setDisplayHomeAsUpEnabled(true);
            bar.setTitle(R.string.sms_card_history_title);
        }
        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        final RecyclerView list = new RecyclerView(this);
        list.setLayoutManager(new LinearLayoutManager(this));
        mAdapter = new HistoryAdapter(this);
        list.setAdapter(mAdapter);
        root.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        mEmpty = createEmptyView();
        root.addView(mEmpty, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
        updateEmptyState();
        mWorker.execute(() -> {
            final List<SmsCard> cards = SmsCardRepository.getHistory();
            ThreadUtil.getMainThreadHandler().post(() -> {
                mAdapter.set(cards);
                updateEmptyState();
            });
        });
    }

    private void updateEmptyState() {
        final boolean empty = mAdapter.getItemCount() == 0;
        mEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
    }

    private View createEmptyView() {
        final TextView view = new TextView(this);
        view.setText(R.string.sms_card_history_empty);
        view.setGravity(Gravity.CENTER);
        view.setTextColor(getColorStateList(R.color.conversation_list_details) != null
                ? getColorStateList(R.color.conversation_list_details).getDefaultColor()
                : 0xff808080);
        final int pad = (int) (24 * getResources().getDisplayMetrics().density);
        view.setPadding(pad, pad, pad, pad);
        return view;
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    @Override
    protected void onDestroy() {
        mWorker.shutdownNow();
        super.onDestroy();
    }

    private static final class HistoryAdapter
            extends RecyclerView.Adapter<HistoryAdapter.Holder> {
        private final ArrayList<SmsCard> mCards = new ArrayList<>();
        private final Context mContext;

        HistoryAdapter(final Context context) {
            mContext = context;
        }

        void set(final List<SmsCard> values) {
            mCards.clear();
            mCards.addAll(values);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull final ViewGroup parent, final int type) {
            final LinearLayout row = new LinearLayout(parent.getContext());
            row.setOrientation(LinearLayout.VERTICAL);
            final int padH = dp(parent.getContext(), 16);
            final int padV = dp(parent.getContext(), 12);
            row.setPadding(padH, padV, padH, padV);
            final TextView title = new TextView(parent.getContext());
            title.setTextAppearance(
                    com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
            final TextView subtitle = new TextView(parent.getContext());
            subtitle.setTextAppearance(
                    com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
            row.addView(title);
            row.addView(subtitle);
            return new Holder(row, title, subtitle);
        }

        @Override
        public void onBindViewHolder(@NonNull final Holder holder, final int position) {
            final SmsCard card = mCards.get(position);
            holder.title.setText(titleOf(card));
            final CharSequence when = DateUtils.getRelativeTimeSpanString(
                    card.parsedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS);
            holder.subtitle.setText(mContext.getString(R.string.sms_card_history_subtitle,
                    Math.round(card.confidence * 100), when));
        }

        @Override
        public int getItemCount() {
            return mCards.size();
        }

        private String titleOf(final SmsCard card) {
            try {
                final JSONObject data = new JSONObject(card.cardData);
                final String summary = firstNonEmpty(data,
                        "transactionType", "company", "trainNumber", "flightNumber",
                        "subject", "serviceType", "otp");
                if (!TextUtils.isEmpty(summary)) return summary;
            } catch (final JSONException ignored) {
                // Fall through to the human readable type label.
            }
            return mContext.getString(labelOf(card.cardType));
        }

        private static String firstNonEmpty(final JSONObject data, final String... keys) {
            for (final String key : keys) {
                final String value = data.optString(key);
                if (!TextUtils.isEmpty(value)) return value;
            }
            return null;
        }

        private static int labelOf(final CardType type) {
            switch (type) {
                case OTP_CARD: return R.string.sms_card_type_otp;
                case BANK_CARD: return R.string.sms_card_type_bank;
                case EXPRESS_CARD: return R.string.sms_card_type_express;
                case TRAIN_CARD: return R.string.sms_card_type_train;
                case FLIGHT_CARD: return R.string.sms_card_type_flight;
                case APPOINTMENT_CARD: return R.string.sms_card_type_appointment;
                case RECHARGE_CARD: return R.string.sms_card_type_recharge;
                default: return R.string.sms_card_title_fallback;
            }
        }

        private static int dp(final Context context, final int value) {
            return (int) (value * context.getResources().getDisplayMetrics().density);
        }

        static final class Holder extends RecyclerView.ViewHolder {
            final TextView title;
            final TextView subtitle;

            Holder(final View view, final TextView title, final TextView subtitle) {
                super(view);
                this.title = title;
                this.subtitle = subtitle;
            }
        }
    }
}
