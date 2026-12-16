package ru.kwmwslsls.tsuyu;

import android.graphics.Rect;
import android.view.View;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

final class GridSpacing extends RecyclerView.ItemDecoration {
    private final int gap;
    GridSpacing(int gap) { this.gap = gap; }

    @Override public void getItemOffsets(Rect out, View view, RecyclerView parent, RecyclerView.State state) {
        int columns = parent.getLayoutManager() instanceof GridLayoutManager
                ? ((GridLayoutManager) parent.getLayoutManager()).getSpanCount() : 1;
        int position = parent.getChildAdapterPosition(view);
        if (position == RecyclerView.NO_POSITION) return;
        int column = position % columns;
        out.left = column == 0 ? 0 : gap / 2;
        out.right = column == columns - 1 ? 0 : gap / 2;
        out.bottom = gap;
    }
}
