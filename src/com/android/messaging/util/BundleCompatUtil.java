/*
 * Copyright (C) 2025 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.messaging.util;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcel;
import android.os.Parcelable;

import java.io.Serializable;

/**
 * Safe accessors for the typed {@code getParcelableExtra(String, Class)} family.
 *
 * <p>Those overloads were added in API 33 (Tiramisu). The app is compiled against
 * SDK 35, so javac emits a direct virtual call and the method reference is baked
 * into the dex. On a device older than API 33 the call has no implementation and
 * the runtime throws {@code NoSuchMethodError} -- this bit the compose screen on
 * ConversationActivity:315, which crashed every time the user picked a recipient.
 *
 * <p>Every call site must funnel through here so the resolution happens at
 * runtime against the actual platform level instead of being decided at compile
 * time. The deprecated raw overloads are equivalent for these uses: the callers
 * always pass the concrete class they cast to, and values coming from an Intent
 * we built ourselves or from the OS are the class declared in the extra's key.
 */
public final class BundleCompatUtil {

    private BundleCompatUtil() {
    }

    private static boolean hasTypedOverloads() {
        // Keep this in sync with the platform: 33 introduced the typed overloads.
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU;
    }

    /**
     * {@code Intent#getParcelableExtra(String, Class)} replacement.
     *
     * @return the extra cast to {@code clazz}, or {@code null} when absent or of
     *         an incompatible type.
     */
    public static <T extends Parcelable> T getParcelableExtra(
            final Intent intent, final String name, final Class<T> clazz) {
        if (intent == null) {
            return null;
        }
        final Parcelable value;
        if (hasTypedOverloads()) {
            value = intent.getParcelableExtra(name, Parcelable.class);
        } else {
            value = intent.getParcelableExtra(name);
        }
        return castOrNull(value, clazz);
    }

    /**
     * {@code Bundle#getParcelable(String, Class)} replacement.
     */
    public static <T extends Parcelable> T getParcelable(
            final Bundle bundle, final String key, final Class<T> clazz) {
        if (bundle == null) {
            return null;
        }
        final Parcelable value;
        if (hasTypedOverloads()) {
            value = bundle.getParcelable(key, Parcelable.class);
        } else {
            value = bundle.getParcelable(key);
        }
        return castOrNull(value, clazz);
    }

    /**
     * {@code Intent#getParcelableArrayListExtra(String, Class)} replacement.
     */
    public static <T extends Parcelable> java.util.ArrayList<T> getParcelableArrayListExtra(
            final Intent intent, final String name, final Class<T> clazz) {
        if (intent == null) {
            return null;
        }
        final java.util.ArrayList<? extends Parcelable> value;
        if (hasTypedOverloads()) {
            value = intent.getParcelableArrayListExtra(name, Parcelable.class);
        } else {
            value = intent.getParcelableArrayListExtra(name);
        }
        if (value == null) {
            return null;
        }
        final java.util.ArrayList<T> out = new java.util.ArrayList<>(value.size());
        for (final Parcelable item : value) {
            final T cast = castOrNull(item, clazz);
            if (cast != null) {
                out.add(cast);
            }
        }
        return out;
    }

    /**
     * {@code Intent#getSerializableExtra(String, Class)} replacement. Unlike the
     * typed platform call this cannot check the type at runtime for arbitrary
     * subclasses, so an incompatible value is reported as {@code null}.
     */
    @SuppressWarnings("unchecked")
    public static <T extends Serializable> T getSerializableExtra(
            final Intent intent, final String name, final Class<T> clazz) {
        if (intent == null) {
            return null;
        }
        final Serializable value = intent.getSerializableExtra(name);
        if (value == null || !clazz.isInstance(value)) {
            return null;
        }
        return (T) value;
    }

    /**
     * {@code Parcel#readParcelable(ClassLoader, Class)} replacement.
     *
     * <p>Same API-33 problem as the Intent/Bundle variants: the two-argument
     * overload only exists on T+, and the unguarded call in MessageData.readFromParcel
     * killed the process on send (MessageData.java:840).
     */
    @SuppressWarnings("deprecation")
    public static <T extends Parcelable> T readParcelable(
            final Parcel in, final ClassLoader loader, final Class<T> clazz) {
        if (in == null) {
            return null;
        }
        final Parcelable value;
        if (hasTypedOverloads()) {
            value = in.readParcelable(loader, Parcelable.class);
        } else {
            value = in.readParcelable(loader);
        }
        return castOrNull(value, clazz);
    }

    private static <T> T castOrNull(final Object value, final Class<T> clazz) {
        if (value == null) {
            return null;
        }
        if (clazz.isInstance(value)) {
            return clazz.cast(value);
        }
        // A stale or hostile extra of the wrong type: behave like the typed
        // overload, which reports null rather than letting a ClassCastException
        // escape into the caller.
        LogUtil.w(LogUtil.BUGLE_TAG, "BundleCompatUtil: unexpected extra type "
                + value.getClass().getName() + ", wanted " + clazz.getName());
        return null;
    }
}