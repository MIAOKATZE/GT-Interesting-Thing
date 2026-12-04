// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtit.common.items.infinitycell;

public class InfinityCellConstants {

    public static final String DISKUUID = "diskuuid";
    public static final String DISKDATA = "diskdata";
    public static final String DISKLIST = "disklist";
    public static final String FLUID_DISKLIST = "fluid_disklist";
    /** 第三方通道（源质等）的桶列表外层键，每条附带 DISK_TYPEID 标明归属通道。 */
    public static final String TYPED_DISKLIST = "disklist_v2";
    public static final String DISK_TYPEID = "typeid";
    /** Legacy cell-item hint. Cleared on mutation as live contents are queried from the storage bucket. */
    public static final String IS_EMPTY = "is_empty";
    public static final String LINKED = "linked";
    public static final String ITEM_TYPE_TAG = "it";
    public static final String ITEM_COUNT_TAG = "ic";
    public static final String FLUID_TYPE_TAG = "ft";
    public static final String FLUID_COUNT_TAG = "fc";
    static final String EXACT_STORED_AMOUNT = "gtitExactStoredAmount";
}
