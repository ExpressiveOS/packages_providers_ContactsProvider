/*
 * Copyright (C) 2009 The Android Open Source Project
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

package com.android.providers.contacts;

import android.content.ContentUris;
import android.content.ContentValues;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.provider.ContactsContract.AggregationExceptions;
import android.provider.ContactsContract.Contacts;
import android.provider.ContactsContract.RawContacts;

import com.android.providers.contacts.ContactsDatabaseHelper.DbProperties;
import com.android.providers.contacts.ContactsDatabaseHelper.Tables;
import com.android.providers.contacts.util.PropertyUtils;

import androidx.test.filters.MediumTest;

import com.android.providers.contacts.ContactLookupKey.LookupKeySegment;
import com.android.providers.contacts.testutil.DataUtil;
import com.android.providers.contacts.testutil.RawContactUtil;

import com.google.common.collect.ImmutableMap;

import java.util.ArrayList;

/**
 * Unit tests for {@link ContactLookupKey}.
 *
 * Run the test like this:
 * <code>
 * adb shell am instrument -e class com.android.providers.contacts.ContactLookupKeyTest -w \
 *         com.android.providers.contacts.tests/android.test.InstrumentationTestRunner
 * </code>
 */
@MediumTest
public class ContactLookupKeyTest extends BaseContactsProvider2Test {

    private static final int LOCAL_ACCOUNT_HASH_CODE =
            ContactLookupKey.getAccountHashCode(
                    AccountWithDataSet.LOCAL.getAccountType(),
                    AccountWithDataSet.LOCAL.getAccountName());

    public void testLookupKeyUsingDisplayNameAndNoAccount() {
        int accountHashCode = LOCAL_ACCOUNT_HASH_CODE;

        long rawContactId1 = RawContactUtil.createRawContactWithName(mResolver, "John", "Doe");
        long rawContactId2 = RawContactUtil.createRawContactWithName(mResolver, "johndoe", null);
        setAggregationException(
                AggregationExceptions.TYPE_KEEP_TOGETHER, rawContactId1, rawContactId2);

        // Normalized display name
        String normalizedName = NameNormalizer.normalize("johndoe");
        String expectedLookupKey = accountHashCode + "r" + rawContactId1 + "-" + normalizedName
                + "." + accountHashCode + "r" + rawContactId2 + "-" + normalizedName;

        long contactId = queryContactId(rawContactId1);
        assertStoredValue(ContentUris.withAppendedId(Contacts.CONTENT_URI, contactId),
                Contacts.LOOKUP_KEY, expectedLookupKey);

        // Find the contact using lookup key by itself
        Uri lookupUri = Uri.withAppendedPath(Contacts.CONTENT_LOOKUP_URI, expectedLookupKey);
        assertStoredValue(lookupUri, Contacts._ID, contactId);

        // Find the contact using both the lookup key and the correct contact ID
        assertStoredValue(ContentUris.withAppendedId(lookupUri, contactId),
                Contacts._ID, contactId);

        // Find the contact using both the lookup key and an incorrect contact ID
        assertStoredValue(ContentUris.withAppendedId(lookupUri, contactId + 1),
                Contacts._ID, contactId);
    }

    public void testLookupKeyUsingSourceIdAndNoAccount() {
        long rawContactId1 = RawContactUtil.createRawContactWithName(mResolver, "John", "Doe");
        storeValue(RawContacts.CONTENT_URI, rawContactId1, RawContacts.SOURCE_ID, "123");

        long rawContactId2 = RawContactUtil.createRawContactWithName(mResolver, "johndoe", null);
        storeValue(RawContacts.CONTENT_URI, rawContactId2, RawContacts.SOURCE_ID, "4.5.6");

        long rawContactId3 = RawContactUtil.createRawContactWithName(mResolver, "john", "dough");
        storeValue(RawContacts.CONTENT_URI, rawContactId3, RawContacts.SOURCE_ID, "http://foo?bar");

        setAggregationException(
                AggregationExceptions.TYPE_KEEP_TOGETHER, rawContactId1, rawContactId2);
        setAggregationException(
                AggregationExceptions.TYPE_KEEP_TOGETHER, rawContactId1, rawContactId3);

        int accountHashCode = LOCAL_ACCOUNT_HASH_CODE;
        // Two source ids, of them escaped
        String expectedLookupKey = accountHashCode + "i123."
                + accountHashCode + "e4..5..6."
                + accountHashCode + "ihttp%3A%2F%2Ffoo%3Fbar";


        long contactId = queryContactId(rawContactId1);
        assertStoredValue(ContentUris.withAppendedId(Contacts.CONTENT_URI, contactId),
                Contacts.LOOKUP_KEY, expectedLookupKey);

        Uri lookupUri = Uri.withAppendedPath(Contacts.CONTENT_LOOKUP_URI, expectedLookupKey);
        assertStoredValue(lookupUri, Contacts._ID, contactId);
    }

    public void testLookupKeySameSourceIdDifferentAccounts() {
        long rawContactId1 = RawContactUtil.createRawContactWithName(mResolver, "Dear", "Doe");
        storeValues(RawContacts.CONTENT_URI, rawContactId1,
                ImmutableMap.of(RawContacts.ACCOUNT_TYPE, "foo", RawContacts.ACCOUNT_NAME, "FOO"));
        storeValue(RawContacts.CONTENT_URI, rawContactId1, RawContacts.SOURCE_ID, "1");

        long rawContactId2 = RawContactUtil.createRawContactWithName(mResolver, "Deer", "Dough");
        storeValues(RawContacts.CONTENT_URI, rawContactId2,
                ImmutableMap.of(RawContacts.ACCOUNT_TYPE, "bar", RawContacts.ACCOUNT_NAME, "BAR"));
        storeValue(RawContacts.CONTENT_URI, rawContactId2, RawContacts.SOURCE_ID, "1");

        assertNotAggregated(rawContactId1, rawContactId2);

        int accountHashCode1 = ContactLookupKey.getAccountHashCode("foo", "FOO");
        int accountHashCode2 = ContactLookupKey.getAccountHashCode("bar", "BAR");

        long contactId1 = queryContactId(rawContactId1);
        assertStoredValue(ContentUris.withAppendedId(Contacts.CONTENT_URI, contactId1),
                Contacts.LOOKUP_KEY, accountHashCode1 + "i1");

        long contactId2 = queryContactId(rawContactId2);
        assertStoredValue(ContentUris.withAppendedId(Contacts.CONTENT_URI, contactId2),
                Contacts.LOOKUP_KEY, accountHashCode2 + "i1");

        Uri lookupUri1 = Uri.withAppendedPath(Contacts.CONTENT_LOOKUP_URI, accountHashCode1 + "i1");
        assertStoredValue(lookupUri1, Contacts._ID, contactId1);

        Uri lookupUri2 = Uri.withAppendedPath(Contacts.CONTENT_LOOKUP_URI, accountHashCode2 + "i1");
        assertStoredValue(lookupUri2, Contacts._ID, contactId2);
    }

    public void testLookupKeyChoosingLargestContact() {
        long rawContactId1 = RawContactUtil.createRawContactWithName(mResolver, "John", "Doe");
        storeValue(RawContacts.CONTENT_URI, rawContactId1, RawContacts.SOURCE_ID, "1");

        long rawContactId2 = RawContactUtil.createRawContactWithName(mResolver, "John", "Doe");
        storeValue(RawContacts.CONTENT_URI, rawContactId2, RawContacts.SOURCE_ID, "2");

        long rawContactId3 = RawContactUtil.createRawContactWithName(mResolver, "John", "Doe");
        storeValue(RawContacts.CONTENT_URI, rawContactId3, RawContacts.SOURCE_ID, "3");
        setAggregationException(
                AggregationExceptions.TYPE_KEEP_TOGETHER, rawContactId1, rawContactId2);
        setAggregationException(
                AggregationExceptions.TYPE_KEEP_TOGETHER, rawContactId1, rawContactId3);

        int accountHashCode = LOCAL_ACCOUNT_HASH_CODE;
        String lookupKey = accountHashCode + "i1." + accountHashCode + "i2."
                + accountHashCode + "i3";

        long contactId = queryContactId(rawContactId1);
        assertStoredValue(ContentUris.withAppendedId(Contacts.CONTENT_URI, contactId),
                Contacts.LOOKUP_KEY, lookupKey);

        setAggregationException(AggregationExceptions.TYPE_KEEP_SEPARATE, rawContactId1,
                rawContactId3);
        setAggregationException(AggregationExceptions.TYPE_KEEP_SEPARATE, rawContactId2,
                rawContactId3);
        assertAggregated(rawContactId1, rawContactId2);
        assertNotAggregated(rawContactId1, rawContactId3);
        assertNotAggregated(rawContactId2, rawContactId3);

        long largerContactId = queryContactId(rawContactId1);
        assertStoredValue(
                ContentUris.withAppendedId(Contacts.CONTENT_URI, largerContactId),
                Contacts.LOOKUP_KEY, accountHashCode + "i1." + accountHashCode + "i2");
        assertStoredValue(
                ContentUris.withAppendedId(Contacts.CONTENT_URI, queryContactId(rawContactId3)),
                Contacts.LOOKUP_KEY, accountHashCode + "i3");

        Uri lookupUri = Uri.withAppendedPath(Contacts.CONTENT_LOOKUP_URI, lookupKey);
        assertStoredValue(lookupUri, Contacts._ID, largerContactId);
    }

    public void testGetLookupUri() {
        long rawContactId1 = RawContactUtil.createRawContactWithName(mResolver, "John", "Doe");
        storeValue(RawContacts.CONTENT_URI, rawContactId1, RawContacts.SOURCE_ID, "1");

        int accountHashCode = LOCAL_ACCOUNT_HASH_CODE;
        long contactId = queryContactId(rawContactId1);
        String lookupUri = "content://com.android.contacts/contacts/lookup/"
                + accountHashCode + "i1/" + contactId;

        Uri contentUri = ContentUris.withAppendedId(Contacts.CONTENT_URI, contactId);
        assertEquals(lookupUri,
                Contacts.getLookupUri(mResolver, contentUri).toString());

        Uri staleLookupUri = ContentUris.withAppendedId(
                Uri.withAppendedPath(Contacts.CONTENT_LOOKUP_URI, accountHashCode + "i1"),
                contactId+2);
        assertEquals(lookupUri,
                Contacts.getLookupUri(mResolver, staleLookupUri).toString());
    }

    public void testParseLookupKey() {
        // Display name
        assertLookupKey("123n1248AC",
                new int[]{123},
                new int[]{ContactLookupKey.LOOKUP_TYPE_DISPLAY_NAME},
                new String[]{"1248AC"});

        // Raw contact ID + display name
        assertLookupKey("123r20-1248AC",
                new int[]{123},
                new int[]{ContactLookupKey.LOOKUP_TYPE_RAW_CONTACT_ID},
                new String[]{"1248AC"});

        // Unescaped source ID
        assertLookupKey("0i1248AC-X",
                new int[]{0},
                new int[]{ContactLookupKey.LOOKUP_TYPE_SOURCE_ID},
                new String[]{"1248AC-X"});

        // Escaped source ID
        assertLookupKey("432e12..48AC",
                new int[]{432},
                new int[]{ContactLookupKey.LOOKUP_TYPE_SOURCE_ID},
                new String[]{"12.48AC"});

        // Compound lookup key
        assertLookupKey("123n1248AC.0i1248AC.432e12..48AC.123n1248AC.123r30-2184CA",
                new int[]{123, 0, 432, 123},
                new int[] {
                        ContactLookupKey.LOOKUP_TYPE_DISPLAY_NAME,
                        ContactLookupKey.LOOKUP_TYPE_SOURCE_ID,
                        ContactLookupKey.LOOKUP_TYPE_SOURCE_ID,
                        ContactLookupKey.LOOKUP_TYPE_DISPLAY_NAME,
                        ContactLookupKey.LOOKUP_TYPE_RAW_CONTACT_ID,
                },
                new String[]{"1248AC", "1248AC", "12.48AC", "1248AC", "2184CA"});
    }

    public void testEmptySourceIdNormalizedAndNoLookupKeyCollision() {
        ContentValues values1 = new ContentValues();
        values1.put(RawContacts.SOURCE_ID, "");
        Uri rawUri1 = mResolver.insert(RawContacts.CONTENT_URI, values1);
        long rawContactId1 = ContentUris.parseId(rawUri1);
        DataUtil.insertStructuredName(mResolver, rawContactId1, "Laura", "Denson");

        ContentValues values2 = new ContentValues();
        values2.put(RawContacts.SOURCE_ID, "");
        Uri rawUri2 = mResolver.insert(RawContacts.CONTENT_URI, values2);
        long rawContactId2 = ContentUris.parseId(rawUri2);
        DataUtil.insertStructuredName(mResolver, rawContactId2, "Michael", "Eisman");

        // Updating SOURCE_ID to empty string should also normalize to NULL.
        storeValue(RawContacts.CONTENT_URI, rawContactId1, RawContacts.SOURCE_ID, "");

        assertStoredValue(ContentUris.withAppendedId(RawContacts.CONTENT_URI, rawContactId1),
                RawContacts.SOURCE_ID, null);
        assertStoredValue(ContentUris.withAppendedId(RawContacts.CONTENT_URI, rawContactId2),
                RawContacts.SOURCE_ID, null);

        long contactId1 = queryContactId(rawContactId1);
        long contactId2 = queryContactId(rawContactId2);
        String lookupKey1 = getStoredValue(
                ContentUris.withAppendedId(Contacts.CONTENT_URI, contactId1),
                Contacts.LOOKUP_KEY);
        String lookupKey2 = getStoredValue(
                ContentUris.withAppendedId(Contacts.CONTENT_URI, contactId2),
                Contacts.LOOKUP_KEY);

        assertFalse("Lookup keys must not collide for empty sourceid contacts",
                lookupKey1.equals(lookupKey2));
        assertFalse("Lookup key must not contain bare sourceid segment",
                lookupKey1.endsWith("i") || lookupKey2.endsWith("i"));

        // Updating custom ringtone via CONTACTS_LOOKUP_ID must update contactId1, not contactId2.
        Uri lookupUri1 = Contacts.getLookupUri(contactId1, lookupKey1);
        ContentValues ringtoneValues = new ContentValues();
        ringtoneValues.put(Contacts.CUSTOM_RINGTONE, "content://media/external/audio/media/263");
        assertEquals(1, mResolver.update(lookupUri1, ringtoneValues, null, null));

        assertStoredValue(ContentUris.withAppendedId(Contacts.CONTENT_URI, contactId1),
                Contacts.CUSTOM_RINGTONE, "content://media/external/audio/media/263");
        assertStoredValue(ContentUris.withAppendedId(Contacts.CONTENT_URI, contactId2),
                Contacts.CUSTOM_RINGTONE, null);
    }

    public void testUpdateByLookupIdRespectsContactIdAndIgnoresEmptySourceIdSegment() {
        long rawContactId1 = RawContactUtil.createRawContactWithName(mResolver, "Laura", "Denson");
        storeValues(RawContacts.CONTENT_URI, rawContactId1,
                ImmutableMap.of(RawContacts.ACCOUNT_TYPE, "com.google",
                        RawContacts.ACCOUNT_NAME, "user@example.com",
                        RawContacts.SOURCE_ID, "srcA"));

        long rawContactId2 = RawContactUtil.createRawContactWithName(mResolver, "Michael", "Eisman");
        storeValues(RawContacts.CONTENT_URI, rawContactId2,
                ImmutableMap.of(RawContacts.ACCOUNT_TYPE, "com.google",
                        RawContacts.ACCOUNT_NAME, "user@example.com",
                        RawContacts.SOURCE_ID, "srcB"));

        long contactId1 = queryContactId(rawContactId1);
        long contactId2 = queryContactId(rawContactId2);
        assertTrue(contactId1 < contactId2);

        // Simulate a legacy DB containing merged local raw_contacts with empty sourceid="" and
        // colliding lookup keys ending in ".<localHash>i".
        long localRaw1 = RawContactUtil.createRawContactWithName(mResolver, "Laura", "Denson");
        long localRaw2 = RawContactUtil.createRawContactWithName(mResolver, "Michael", "Eisman");
        setAggregationException(AggregationExceptions.TYPE_KEEP_TOGETHER, rawContactId1, localRaw1);
        setAggregationException(AggregationExceptions.TYPE_KEEP_TOGETHER, rawContactId2, localRaw2);
        contactId1 = queryContactId(rawContactId1);
        contactId2 = queryContactId(rawContactId2);

        SQLiteDatabase db = getContactsProvider().getDatabaseHelper().getWritableDatabase();
        int googleHash = ContactLookupKey.getAccountHashCode("com.google", "user@example.com");
        String legacyKey1 = googleHash + "isrcA." + LOCAL_ACCOUNT_HASH_CODE + "i";
        String legacyKey2 = googleHash + "isrcB." + LOCAL_ACCOUNT_HASH_CODE + "i";
        db.execSQL("UPDATE " + Tables.RAW_CONTACTS + " SET " + RawContacts.SOURCE_ID
                + "='' WHERE " + RawContacts._ID + " IN (" + localRaw1 + "," + localRaw2 + ")");
        db.execSQL("UPDATE " + Tables.CONTACTS + " SET " + Contacts.LOOKUP_KEY
                + "=? WHERE " + Contacts._ID + "=?", new Object[] { legacyKey1, contactId1 });
        db.execSQL("UPDATE " + Tables.CONTACTS + " SET " + Contacts.LOOKUP_KEY
                + "=? WHERE " + Contacts._ID + "=?", new Object[] { legacyKey2, contactId2 });

        // 1. Lookup by legacy key without ID must ignore empty segment and resolve to contactId1.
        Uri legacyLookupOnly = Uri.withAppendedPath(Contacts.CONTENT_LOOKUP_URI, legacyKey1);
        assertStoredValue(legacyLookupOnly, Contacts._ID, contactId1);

        // 2. Update via CONTACTS_LOOKUP_ID must update contactId1, NOT contactId2.
        Uri legacyLookupWithId = Contacts.getLookupUri(contactId1, legacyKey1);
        ContentValues ringtoneValues = new ContentValues();
        ringtoneValues.put(Contacts.CUSTOM_RINGTONE, "content://media/external/audio/media/999");
        assertEquals(1, mResolver.update(legacyLookupWithId, ringtoneValues, null, null));

        assertStoredValue(ContentUris.withAppendedId(Contacts.CONTENT_URI, contactId1),
                Contacts.CUSTOM_RINGTONE, "content://media/external/audio/media/999");
        assertStoredValue(ContentUris.withAppendedId(Contacts.CONTENT_URI, contactId2),
                Contacts.CUSTOM_RINGTONE, null);

        // 3. Background cleanup must normalize sourceid="" -> NULL and rebuild lookup keys.
        PropertyUtils.setProperty(db, DbProperties.EMPTY_SOURCE_ID_CLEANED, "0");
        getContactsProvider().performBackgroundTask(
                ContactsProvider2.BACKGROUND_TASK_CLEANUP_EMPTY_SOURCE_IDS, null);

        assertStoredValue(ContentUris.withAppendedId(RawContacts.CONTENT_URI, localRaw1),
                RawContacts.SOURCE_ID, null);
        assertStoredValue(ContentUris.withAppendedId(RawContacts.CONTENT_URI, localRaw2),
                RawContacts.SOURCE_ID, null);
        String repairedKey1 = getStoredValue(
                ContentUris.withAppendedId(Contacts.CONTENT_URI, contactId1),
                Contacts.LOOKUP_KEY);
        String repairedKey2 = getStoredValue(
                ContentUris.withAppendedId(Contacts.CONTENT_URI, contactId2),
                Contacts.LOOKUP_KEY);
        assertFalse("Repaired lookup key must no longer end with empty sourceid segment",
                repairedKey1.endsWith(LOCAL_ACCOUNT_HASH_CODE + "i"));
        assertFalse("Repaired lookup key must no longer end with empty sourceid segment",
                repairedKey2.endsWith(LOCAL_ACCOUNT_HASH_CODE + "i"));
        assertEquals("1", PropertyUtils.getProperty(db, DbProperties.EMPTY_SOURCE_ID_CLEANED, "0"));
    }

    private void assertLookupKey(String lookupKey, int[] accountHashCodes, int[] types,
            String[] keys) {
        ContactLookupKey key = new ContactLookupKey();
        ArrayList<LookupKeySegment> list = key.parse(lookupKey);
        assertEquals(types.length, list.size());

        for (int i = 0; i < accountHashCodes.length; i++) {
            LookupKeySegment segment = list.get(i);
            assertEquals(accountHashCodes[i], segment.accountHashCode);
            assertEquals(types[i], segment.lookupType);
            assertEquals(keys[i], segment.key);
        }
    }
}

