package app.openring.sync;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Android says that a Bluetooth device connected, also while the app is closed. If it is the car, {@link Car} shows its message. */
public final class CarNear extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (!BluetoothDevice.ACTION_ACL_CONNECTED.equals(i.getAction())) return; // only Android itself can send this one
        Car.near(c, (BluetoothDevice) i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE), goAsync());
    }
}
