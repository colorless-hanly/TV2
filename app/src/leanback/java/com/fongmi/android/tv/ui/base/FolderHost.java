package com.fongmi.android.tv.ui.base;

/**
 * 承载 FolderFragment 的活动宿主。
 * 分类面板既可能挂在 VodActivity，也可能挂在 HomeActivity，
 * 因此不能用具体类型强转。
 */
public interface FolderHost {

    void closeFilter();
}