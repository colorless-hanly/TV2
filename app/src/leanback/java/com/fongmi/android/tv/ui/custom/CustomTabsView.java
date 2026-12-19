package com.fongmi.android.tv.ui.custom;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.leanback.widget.HorizontalGridView;

import com.fongmi.android.tv.utils.ResUtil;

/**
 * 两端渐隐的标签栏。
 * <p>
 * 系统自带的 {@code android:requiresFadingEdge} 对 RecyclerView 系无效：
 * 它按 {@code getLeftFadingEdgeStrength()} 取强度，而该值由 View 自身的滚动决定，
 * RecyclerView 的滚动交给 LayoutManager，强度恒为 0，实测两端依旧是直角切断。
 * <p>
 * 这里改成在自己的绘制层里擦除：先 saveLayer 收集标签栏的绘制，
 * 再用 DST_OUT 在两端各画一条 alpha 渐变的矩形，把这些像素的透明度抹掉。
 * 相比叠加一层背景色遮罩，擦除不依赖背景色，壁纸怎么换都不会露出色块。
 */
public class CustomTabsView extends HorizontalGridView {

    private final Paint fadePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /**
     * 渐隐带在控件边界外多留一点，给焦点环的溢出绘制让位：
     * saveLayer 会裁到层边界，不多留就会把第一个标签的外圈描边切掉。
     */
    private final int overflow;
    private final int fadeWidth;
    private Shader fadeLeft;
    private Shader fadeRight;
    private int fadeFor;

    public CustomTabsView(@NonNull Context context) {
        this(context, null);
    }

    public CustomTabsView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public CustomTabsView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        fadePaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        overflow = ResUtil.dp2px(8);
        fadeWidth = ResUtil.dp2px(32);
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        // 不能用 canScrollHorizontally()：BaseGridView 的 computeHorizontalScrollRange()
        // 恒返回 0，那边永远判定为「滚不动」，两端就都不渐隐。
        // 直接看子 View 有没有被容器边缘切掉，既能反映真实状态，也天然覆盖
        // 「滚到端点就收起渐隐」的语义。
        boolean left = isClipped(true);
        boolean right = isClipped(false);
        if (!left && !right) {
            super.dispatchDraw(canvas);
            return;
        }
        int save = canvas.saveLayer(-overflow, -overflow, getWidth() + overflow, getHeight() + overflow, null);
        super.dispatchDraw(canvas);
        if (left) {
            fadePaint.setShader(getFade(true));
            canvas.drawRect(0, 0, fadeWidth, getHeight(), fadePaint);
        }
        if (right) {
            fadePaint.setShader(getFade(false));
            canvas.drawRect(getWidth() - fadeWidth, 0, getWidth(), getHeight(), fadePaint);
        }
        fadePaint.setShader(null);
        canvas.restoreToCount(save);
    }

    private boolean isClipped(boolean left) {
        if (getChildCount() == 0) return false;
        View child = getChildAt(left ? 0 : getChildCount() - 1);
        return left ? child.getLeft() < getPaddingStart() : child.getRight() > getWidth() - getPaddingEnd();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        // 渐变坐标依赖宽度，尺寸变了必须重算，否则右端渐隐会落在错误的位置。
        fadeLeft = null;
        fadeRight = null;
        fadeFor = w;
    }

    /**
     * DST_OUT 只看 alpha，颜色本身不参与运算，用黑色即可。
     */
    private Shader getFade(boolean left) {
        if (fadeFor != getWidth()) {
            fadeLeft = null;
            fadeRight = null;
            fadeFor = getWidth();
        }
        Shader cached = left ? fadeLeft : fadeRight;
        if (cached != null) return cached;
        float from = left ? 0 : getWidth() - fadeWidth;
        float to = left ? fadeWidth : getWidth();
        Shader shader = new LinearGradient(from, 0, to, 0, 0xFF000000, 0x00000000, Shader.TileMode.CLAMP);
        if (left) fadeLeft = shader;
        else fadeRight = shader;
        return shader;
    }
}