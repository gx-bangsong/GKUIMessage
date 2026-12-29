/* Copyright (C) 2026 SPDX-License-Identifier: Apache-2.0 */
package com.android.messaging.ui.card;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.provider.CalendarContract;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.android.messaging.R;
import com.android.messaging.card.CardType;
import com.android.messaging.card.SmsCard;
import com.android.messaging.card.SmsCardRepository;
import com.android.messaging.card.SmsCardSettings;
import com.android.messaging.util.ColorContrastUtil;
import com.android.messaging.util.ThreadUtil;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * MD3 visual renderer for a persisted local SMS card placed above the message bubble.
 *
 * <p>All visible strings come from resources, the expand affordance is a real icon with a
 * 48dp touch target, and every colour is resolved from the active Material theme so that
 * light/dark and dynamic colour both stay legible.
 */
public final class SmsCardView extends MaterialCardView {
    private static final ExecutorService LOADER = Executors.newSingleThreadExecutor(runnable -> {
        final Thread thread = new Thread(runnable, "SmsCardViewLoader");
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });

    private static final float CONFIDENCE_VISIBLE = .5f;
    private static final float CONFIDENCE_TRUSTED = .8f;

    private final LinearLayout mRoot;
    private final LinearLayout mHeader;
    private final TextView mTitle;
    private final Chip mStatus;
    private final ImageView mExpand;
    private final LinearLayout mDetails;
    private final LinearLayout mActions;
    private final HorizontalScrollView mActionsScroll;
    private final int mTouchTarget;
    @Nullable private SmsCard mCard;
    private long mBoundMessageId = -1;
    private boolean mExpanded;

    public SmsCardView(final Context context, final android.util.AttributeSet attrs) {
        super(context, attrs);
        setRadius(dp(16));
        setCardElevation(dp(1));
        setUseCompatPadding(true);
        setCardBackgroundColor(themeColor(com.google.android.material.R.attr.colorSurface,
                0xfff6f3f8));
        mTouchTarget = getResources().getDimensionPixelSize(R.dimen.sms_card_touch_target);

        mRoot = vertical();
        mRoot.setPadding(dp(16), dp(12), dp(12), dp(12));
        addView(mRoot, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        mHeader = new LinearLayout(context);
        mHeader.setGravity(Gravity.CENTER_VERTICAL);
        mHeader.setOrientation(LinearLayout.HORIZONTAL);
        mTitle = new TextView(context);
        mTitle.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleMedium);
        mTitle.setTextColor(themeColor(com.google.android.material.R.attr.colorOnSurface, 0xff1b1b1f));
        mTitle.setMaxLines(2);
        mTitle.setEllipsize(TextUtils.TruncateAt.END);
        mHeader.addView(mTitle, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));

        mStatus = new Chip(context, null, com.google.android.material.R.attr.chipStyle);
        mStatus.setCheckable(false);
        mStatus.setClickable(false);
        mStatus.setSingleLine(true);
        mStatus.setEllipsize(TextUtils.TruncateAt.END);
        mStatus.setMaxWidth(getResources().getDimensionPixelSize(
                R.dimen.sms_card_status_max_width));
        mStatus.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelLarge);
        mHeader.addView(mStatus);

        mExpand = new ImageView(context);
        mExpand.setScaleType(ImageView.ScaleType.CENTER);
        mExpand.setImageResource(R.drawable.ic_sms_card_expand_more);
        mExpand.setContentDescription(context.getString(R.string.sms_card_expand));
        mExpand.setBackgroundResource(borderlessSelectable(context));
        mExpand.setClickable(true);
        mExpand.setFocusable(true);
        final LinearLayout.LayoutParams expandParams =
                new LinearLayout.LayoutParams(mTouchTarget, mTouchTarget);
        expandParams.setMarginEnd(-dp(8));
        mHeader.addView(mExpand, expandParams);
        mRoot.addView(mHeader);

        mDetails = vertical();
        mDetails.setPadding(0, dp(4), 0, 0);
        mRoot.addView(mDetails);

        mActions = new LinearLayout(context);
        mActions.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        mActions.setOrientation(LinearLayout.HORIZONTAL);
        mActionsScroll = new HorizontalScrollView(context);
        mActionsScroll.setHorizontalScrollBarEnabled(false);
        mActionsScroll.setFillViewport(false);
        mActionsScroll.addView(mActions, new HorizontalScrollView.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        mRoot.addView(mActionsScroll, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        mExpand.setOnClickListener(view -> {
            if (mCard == null) return;
            mExpanded = !mExpanded;
            applyExpandedState();
            final long id = mCard.id;
            LOADER.execute(() -> SmsCardRepository.setExpanded(id, mExpanded));
            requestLayout();
        });

        setVisibility(GONE);
    }

    /** Starts an off-main-thread lookup. A recycled view ignores stale async results. */
    public void bind(final long messageId) {
        mBoundMessageId = messageId;
        mCard = null;
        setVisibility(GONE);
        LOADER.execute(() -> {
            final SmsCard card = SmsCardRepository.getBestForMessage(messageId);
            ThreadUtil.getMainThreadHandler().post(() -> {
                if (mBoundMessageId != messageId) return;
                mCard = card;
                render();
            });
        });
    }

    private void render() {
        if (mCard == null || mCard.confidence < CONFIDENCE_VISIBLE
                || !SmsCardSettings.isTypeEnabled(getContext(), mCard.cardType)) {
            setVisibility(GONE);
            requestLayout();
            return;
        }
        final JSONObject data;
        try { data = new JSONObject(mCard.cardData); }
        catch (final JSONException exception) { setVisibility(GONE); return; }
        setVisibility(VISIBLE);
        mTitle.setText(titleFor(mCard.cardType, data));
        mStatus.setText(statusFor(mCard.cardType, data));
        final int statusBackground = colorFor(mCard.cardType);
        mStatus.setChipBackgroundColor(ColorStateList.valueOf(statusBackground));
        mStatus.setTextColor(ColorContrastUtil.readableContentColor(statusBackground));
        mExpanded = mCard.isExpanded || mCard.confidence >= CONFIDENCE_TRUSTED;
        mDetails.removeAllViews();
        addFields(data);
        buildActions(data);
        applyExpandedState();
        requestLayout();
    }

    private void applyExpandedState() {
        mDetails.setVisibility(mExpanded ? VISIBLE : GONE);
        mExpand.setImageResource(mExpanded
                ? R.drawable.ic_sms_card_expand_less : R.drawable.ic_sms_card_expand_more);
        mExpand.setContentDescription(getContext().getString(mExpanded
                ? R.string.sms_card_collapse : R.string.sms_card_expand));
    }

    private void addFields(@NonNull final JSONObject data) {
        final Iterator<String> keys = data.keys();
        while (keys.hasNext()) {
            final String key = keys.next();
            if ("cardType".equals(key) || "status".equals(key) || "sourceApp".equals(key)) continue;
            final String value = data.optString(key);
            if (TextUtils.isEmpty(value)) continue;
            final LinearLayout row = new LinearLayout(getContext());
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(2), 0, dp(2));
            final TextView label = new TextView(getContext());
            label.setText(labelFor(key));
            label.setTextAppearance(
                    com.google.android.material.R.style.TextAppearance_Material3_BodyMedium);
            label.setTextColor(themeColor(
                    com.google.android.material.R.attr.colorOnSurfaceVariant, 0xff45464f));
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(label, new LinearLayout.LayoutParams(dp(96), LayoutParams.WRAP_CONTENT));
            final TextView text = new TextView(getContext());
            text.setText(value);
            text.setTextAppearance(
                    com.google.android.material.R.style.TextAppearance_Material3_BodyMedium);
            text.setTextColor(themeColor(com.google.android.material.R.attr.colorOnSurface,
                    0xff1b1b1f));
            row.addView(text, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
            if (isCoreField(key)) {
                final MaterialButton copy = actionButton(R.string.sms_card_copy);
                copy.setOnClickListener(view -> copy(value));
                row.addView(copy);
            }
            mDetails.addView(row);
        }
        if (mCard != null && mCard.cardType == CardType.OTP_CARD) {
            final TextView source = new TextView(getContext());
            source.setText(data.optString("sourceApp",
                    getContext().getString(R.string.sms_card_otp_source_default)));
            source.setTextAppearance(
                    com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
            source.setTextColor(themeColor(
                    com.google.android.material.R.attr.colorOnSurfaceVariant, 0xff45464f));
            source.setPadding(0, dp(4), 0, 0);
            mDetails.addView(source);
        }
    }

    private void buildActions(@NonNull final JSONObject data) {
        mActions.removeAllViews();
        final List<MaterialButton> buttons = new ArrayList<>();
        switch (mCard.cardType) {
            case OTP_CARD:
                buttons.add(button(R.string.sms_card_action_copy_code,
                        view -> copy(data.optString("otp"))));
                break;
            case BANK_CARD:
            case RECHARGE_CARD:
                buttons.add(button(R.string.sms_card_action_copy_amount,
                        view -> copy(data.optString("amount"))));
                buttons.add(button(R.string.sms_card_action_copy_detail,
                        view -> copy(data.toString())));
                break;
            case EXPRESS_CARD:
                buttons.add(button(R.string.sms_card_action_copy_tracking,
                        view -> copy(data.optString("trackingNumber"))));
                buttons.add(button(R.string.sms_card_action_track, view -> browser(
                        "https://www.baidu.com/s?wd="
                                + Uri.encode(data.optString("trackingNumber") + " 物流"))));
                break;
            case TRAIN_CARD:
                buttons.add(button(R.string.sms_card_action_add_calendar, this::addCalendar));
                buttons.add(button(R.string.sms_card_action_copy_train,
                        view -> copy(data.optString("trainNumber"))));
                buttons.add(button(R.string.sms_card_action_view_train,
                        view -> browser("https://www.12306.cn")));
                break;
            case FLIGHT_CARD:
                buttons.add(button(R.string.sms_card_action_add_calendar, this::addCalendar));
                buttons.add(button(R.string.sms_card_action_copy_flight,
                        view -> copy(data.optString("flightNumber"))));
                buttons.add(button(R.string.sms_card_action_flight_status,
                        view -> launchFlightStatus(data.optString("flightNumber"))));
                break;
            case APPOINTMENT_CARD:
                buttons.add(button(R.string.sms_card_action_add_calendar, this::addCalendar));
                if (!TextUtils.isEmpty(data.optString("location"))) {
                    buttons.add(button(R.string.sms_card_action_copy_address,
                            view -> copy(data.optString("location"))));
                }
                if (!TextUtils.isEmpty(data.optString("contactPhone"))) {
                    buttons.add(button(R.string.sms_card_action_call,
                            view -> call(data.optString("contactPhone"))));
                }
                break;
            default:
                break;
        }
        // MD3 allows at most two text buttons; anything else moves into an overflow menu
        // so that no action is silently clipped at the card edge.
        final int inline = Math.min(2, buttons.size());
        for (int i = 0; i < inline; i++) mActions.addView(buttons.get(i));
        if (buttons.size() > inline) {
            final MaterialButton more = actionButton(R.string.sms_card_more);
            more.setOnClickListener(view -> showOverflow(view, buttons.subList(inline, buttons.size())));
            mActions.addView(more);
        }
    }

    private MaterialButton button(final int textRes, final View.OnClickListener listener) {
        final MaterialButton button = actionButton(textRes);
        button.setOnClickListener(listener);
        return button;
    }

    private MaterialButton actionButton(final int textRes) {
        final MaterialButton button = new MaterialButton(getContext(), null,
                com.google.android.material.R.attr.borderlessButtonStyle);
        button.setText(textRes);
        button.setTextAppearance(
                com.google.android.material.R.style.TextAppearance_Material3_LabelLarge);
        button.setMinHeight(mTouchTarget);
        button.setMinWidth(0);
        button.setPadding(dp(12), 0, dp(12), 0);
        return button;
    }

    private void copy(@Nullable final String text) {
        if (TextUtils.isEmpty(text)) return;
        final ClipboardManager clipboard = (ClipboardManager) getContext().getSystemService(
                Context.CLIPBOARD_SERVICE);
        if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText("SMS card", text));
    }

    private void browser(@NonNull final String url) {
        try { getContext().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (final RuntimeException ignored) { }
    }

    private void launchFlightStatus(@NonNull final String flightNumber) {
        final Intent umetrip = getContext().getPackageManager().getLaunchIntentForPackage(
                "com.umetrip.android.msky.app");
        if (umetrip != null) {
            umetrip.putExtra(Intent.EXTRA_TEXT, flightNumber);
            try { getContext().startActivity(umetrip); return; } catch (final RuntimeException ignored) { }
        }
        browser("https://www.flightradar24.com/data/flights/" + Uri.encode(flightNumber));
    }

    private void call(@NonNull final String phone) {
        try { getContext().startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone))); }
        catch (final RuntimeException ignored) { }
    }

    private void addCalendar(@NonNull final View view) {
        if (mCard == null) return;
        final Intent intent = new Intent(Intent.ACTION_INSERT)
                .setData(CalendarContract.Events.CONTENT_URI);
        intent.putExtra(CalendarContract.Events.TITLE, mTitle.getText().toString());
        try { getContext().startActivity(intent); } catch (final RuntimeException ignored) { }
    }

    @NonNull private String titleFor(final CardType type, final JSONObject data) {
        switch (type) {
            case OTP_CARD:
                return getContext().getString(R.string.sms_card_label_otp) + " "
                        + data.optString("otp");
            case BANK_CARD: {
                final String kind = data.optString("transactionType",
                        getContext().getString(R.string.sms_card_title_transaction));
                return getContext().getString(R.string.sms_card_title_notice, kind);
            }
            case EXPRESS_CARD:
                return data.optString("company",
                        getContext().getString(R.string.sms_card_express_company_default));
            case TRAIN_CARD:
                return data.optString("trainNumber",
                        getContext().getString(R.string.sms_card_title_train));
            case FLIGHT_CARD:
                return data.optString("flightNumber",
                        getContext().getString(R.string.sms_card_title_flight));
            case APPOINTMENT_CARD:
                return data.optString("subject",
                        getContext().getString(R.string.sms_card_title_appointment));
            case RECHARGE_CARD:
                return data.optString("serviceType",
                        getContext().getString(R.string.sms_card_title_recharge));
            default:
                return getContext().getString(R.string.sms_card_title_fallback);
        }
    }

    @NonNull private String statusFor(final CardType type, final JSONObject data) {
        if (type == CardType.EXPRESS_CARD) {
            switch (data.optString("status", "IN_TRANSIT")) {
                case "DELIVERED":
                    return getContext().getString(R.string.sms_card_express_delivered);
                case "OUT_FOR_DELIVERY":
                    return getContext().getString(R.string.sms_card_express_out_for_delivery);
                case "PENDING_PICKUP":
                    return getContext().getString(R.string.sms_card_express_pending_pickup);
                case "COLLECTED":
                    return getContext().getString(R.string.sms_card_express_collected);
                default:
                    return getContext().getString(R.string.sms_card_express_in_transit);
            }
        }
        return getContext().getString(mCard.confidence >= CONFIDENCE_TRUSTED
                ? R.string.sms_card_status_recognized : R.string.sms_card_status_tap_expand);
    }

    /** Status colours follow the active M3 tonal palette instead of fixed hex values. */
    private int colorFor(final CardType type) {
        switch (type) {
            case EXPRESS_CARD:
                return themeColor(com.google.android.material.R.attr.colorTertiaryContainer,
                        0xffffdcc2);
            case BANK_CARD:
                return themeColor(com.google.android.material.R.attr.colorSecondaryContainer,
                        0xffe8def8);
            case OTP_CARD:
                return themeColor(com.google.android.material.R.attr.colorPrimaryContainer,
                        0xffeaddff);
            default:
                return themeColor(com.google.android.material.R.attr.colorSurfaceVariant,
                        0xffe7e0ec);
        }
    }

    @NonNull private String labelFor(@NonNull final String key) {
        final int res;
        switch (key) {
            case "amount": res = R.string.sms_card_label_amount; break;
            case "accountLast4": res = R.string.sms_card_label_account_last4; break;
            case "merchantName": res = R.string.sms_card_label_merchant_name; break;
            case "balance": res = R.string.sms_card_label_balance; break;
            case "currency": res = R.string.sms_card_label_currency; break;
            case "transactionType": res = R.string.sms_card_label_transaction_type; break;
            case "otp": res = R.string.sms_card_label_otp; break;
            case "trackingNumber": res = R.string.sms_card_label_tracking_number; break;
            case "pickupCode": res = R.string.sms_card_label_pickup_code; break;
            case "estimatedDelivery": res = R.string.sms_card_label_estimated_delivery; break;
            case "location": res = R.string.sms_card_label_location; break;
            case "company": res = R.string.sms_card_label_company; break;
            case "trainNumber": res = R.string.sms_card_label_train_number; break;
            case "route": res = R.string.sms_card_label_route; break;
            case "departureTime": res = R.string.sms_card_label_departure_time; break;
            case "seatNumber": res = R.string.sms_card_label_seat_number; break;
            case "flightNumber": res = R.string.sms_card_label_flight_number; break;
            case "gate": res = R.string.sms_card_label_gate; break;
            case "airline": res = R.string.sms_card_label_airline; break;
            case "subject": res = R.string.sms_card_label_subject; break;
            case "dateTime": res = R.string.sms_card_label_date_time; break;
            case "contactPhone": res = R.string.sms_card_label_contact_phone; break;
            case "serviceType": res = R.string.sms_card_label_service_type; break;
            case "account": res = R.string.sms_card_label_account; break;
            case "expiry": res = R.string.sms_card_label_expiry; break;
            default: return key.replaceAll("([A-Z])", " $1").trim();
        }
        return getContext().getString(res);
    }

    private boolean isCoreField(@NonNull final String key) {
        return "otp".equals(key) || "amount".equals(key) || "trackingNumber".equals(key)
                || "trainNumber".equals(key) || "flightNumber".equals(key);
    }

    private void showOverflow(@NonNull final View anchor, @NonNull final List<MaterialButton> extras) {
        final android.widget.PopupMenu popup = new android.widget.PopupMenu(getContext(), anchor);
        for (int i = 0; i < extras.size(); i++) {
            final MaterialButton source = extras.get(i);
            popup.getMenu().add(0, i, i, source.getText());
        }
        popup.setOnMenuItemClickListener(item -> {
            final MaterialButton target = extras.get(item.getItemId());
            return target.performClick();
        });
        popup.show();
    }
    private LinearLayout vertical() {
        final LinearLayout layout = new LinearLayout(getContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private int dp(final int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    private int themeColor(final int attr, final int fallback) {
        return ColorContrastUtil.resolveThemeColor(getContext(), attr, fallback);
    }

    /** {@code ?attr/selectableItemBackgroundBorderless} without a theme lookup crash. */
    private static int borderlessSelectable(@NonNull final Context context) {
        final TypedValue value = new TypedValue();
        if (context.getTheme().resolveAttribute(
                android.R.attr.selectableItemBackgroundBorderless, value, true)) {
            return value.resourceId;
        }
        return ContextCompat.getColor(context, android.R.color.transparent);
    }
}
