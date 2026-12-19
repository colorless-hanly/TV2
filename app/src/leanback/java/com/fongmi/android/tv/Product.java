package com.fongmi.android.tv;

import com.fongmi.android.tv.bean.Style;
import com.fongmi.android.tv.utils.ResUtil;

public class Product {

    /**
     * 内容区左右安全边距（单边，单位 dp）。
     * <p>
     * 曾按 Google TV 规范试过 48dp，实测在 960dp 基准下横向留白过重，
     * 一屏能放的内容明显变少，观感不如原来的 24dp，故回调。
     * <p>
     * 卡片/剧集按钮的宽度都是按「屏宽 − 左右边距 − 行间距」算出来的，
     * 所有涉及这个值的地方都必须引用本常量，否则网格会错位。
     * 与 res/values/dimens.xml 的 content_padding 必须保持一致。
     */
    public static final int SCREEN_PADDING_DP = 24;

    /** 内容区左右边距之和，供宽度计算使用。 */
    public static int getScreenPadding() {
        return ResUtil.dp2px(SCREEN_PADDING_DP * 2);
    }

    public static int getDeviceType() {
        return 0;
    }

    public static int getColumn() {
        return Math.abs(Setting.getSize() - 7);
    }

    public static int getColumn(Style style) {
        return style.isLand() ? getColumn() - 1 : getColumn();
    }

    public static int[] getSpec(Style style) {
        int column = getColumn(style);
        int space = getScreenPadding() + ResUtil.dp2px(16 * (column - 1));
        if (style.isOval()) space += ResUtil.dp2px(column * 16);
        return getSpec(space, column, style);
    }

    public static int[] getSpec(int space, int column, Style style) {
        int base = ResUtil.getScreenWidth() - space;
        int width = base / column;
        int height = (int) (width / style.getRatio());
        return new int[]{width, height};
    }

    public static int getEms() {
        return Math.min(Math.round((float) ResUtil.getScreenWidth() / ResUtil.sp2px(24)), 35);
    }
}
