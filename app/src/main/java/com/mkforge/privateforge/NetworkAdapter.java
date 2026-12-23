package com.mkforge.privateforge;

import android.widget.BaseAdapter;
import java.util.ArrayList;
import android.view.View;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import android.widget.TextView;

class NetworkAdapter extends BaseAdapter {

    private final MainActivity activity;
    private final ArrayList<String> networks;

    NetworkAdapter(MainActivity activity, ArrayList<String> networks) {
        this.activity = activity;
        this.networks = networks;
    }

    @Override
    public int getCount() {
        return networks.size();
    }

    @Override
    public Object getItem(int position) {
        return networks.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        if (convertView == null) {
            convertView = LayoutInflater.from(activity)
                .inflate(R.layout.network_list_item, parent, false);
        }

        ((TextView) convertView.findViewById(R.id.network_name))
            .setText(networks.get(position));
        convertView.findViewById(R.id.remove_button)
            .setOnClickListener(v -> {
                if (position < networks.size()) {
                    activity.removeNetwork(position);
                }
            });
            
        return convertView;
    }
}