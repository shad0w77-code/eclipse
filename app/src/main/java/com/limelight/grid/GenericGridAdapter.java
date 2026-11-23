package com.limelight.grid;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.TextView;

import com.limelight.R;

import java.util.ArrayList;

public abstract class GenericGridAdapter<T> extends BaseAdapter {
    protected final Context context;
    private int layoutId;
    final ArrayList<T> itemList = new ArrayList<>();
    private final LayoutInflater inflater;

    GenericGridAdapter(Context context, int layoutId) {
        this.context = context;
        this.layoutId = layoutId;

        this.inflater = (LayoutInflater) context.getSystemService(Context.LAYOUT_INFLATER_SERVICE);
    }

    void setLayoutId(int layoutId) {
        if (layoutId != this.layoutId) {
            this.layoutId = layoutId;

            // Force the view to be redrawn with the new layout
            notifyDataSetInvalidated();
        }
    }

    public void clear() {
        itemList.clear();
    }

    @Override
    public int getCount() {
        return itemList.size();
    }

    @Override
    public Object getItem(int i) {
        return itemList.get(i);
    }

    @Override
    public long getItemId(int i) {
        return i;
    }

    public abstract void populateView(View parentView, ImageView imgView, RelativeLayout gridMask, ProgressBar prgView, TextView txtView, ImageView overlayView, T obj);

    // PC Cloud: card size fitted to the screen (0 = use the layout's own size)
    private int fitItemWidth, fitItemHeight;

    public void setFitItemSize(int widthPx, int heightPx) {
        fitItemWidth = widthPx;
        fitItemHeight = heightPx;
        notifyDataSetChanged();
    }

    @Override
    public View getView(int i, View convertView, ViewGroup viewGroup) {
        if (convertView == null) {
            convertView = inflater.inflate(layoutId, viewGroup, false);
        }
        if (fitItemHeight > 0) {
            ViewGroup.LayoutParams lp = convertView.getLayoutParams();
            if (lp != null && (lp.width != fitItemWidth || lp.height != fitItemHeight)) {
                lp.width = fitItemWidth;
                lp.height = fitItemHeight;
                convertView.setLayoutParams(lp);
            }
        }

        ImageView imgView = convertView.findViewById(R.id.grid_image);
        RelativeLayout gridMask = convertView.findViewById(R.id.grid_mask);
        ImageView overlayView = convertView.findViewById(R.id.grid_overlay);
        TextView txtView = convertView.findViewById(R.id.grid_text);
        ProgressBar prgView = convertView.findViewById(R.id.grid_spinner);

        populateView(convertView, imgView, gridMask, prgView, txtView, overlayView, itemList.get(i));

        return convertView;
    }
}
