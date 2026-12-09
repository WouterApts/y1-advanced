package advanced.y1.idleprobe;

import android.app.Activity;
import android.app.Instrumentation;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.os.Bundle;
import android.os.SystemClock;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** Connects to the virtual Y1 through Android's Bluetooth stack and checks it against the recorded idle session. */
public class IdleProbe extends Instrumentation {
    private static final String NAME = "NESP-5101";
    private static final String ADDRESS = "C2:00:00:00:51:01";
    private final BlockingQueue<String> events = new LinkedBlockingQueue<>();
    private String fixture;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        fixture = args.getString("fixture", "01");
        start();
    }

    private static UUID uuid(String id) {
        return UUID.fromString("0000" + id + "-0000-1000-8000-00805f9b34fb");
    }

    private final BluetoothGattCallback callbacks = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt g, int status, int state) {
            events.add("link " + status + " " + state);
        }
        @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
            events.add("services " + status);
        }
        @Override public void onMtuChanged(BluetoothGatt g, int mtu, int status) {
            events.add("mtu " + status + " " + mtu);
        }
        @Override public void onCharacteristicRead(BluetoothGatt g,
                BluetoothGattCharacteristic c, byte[] data, int status) {
            events.add("read " + c.getUuid() + " " + status + " " + Arrays.toString(data));
        }
        @Override public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) {
            events.add("subscribe " + d.getCharacteristic().getUuid() + " " + status);
        }
    };

    private void expect(String expected) throws Exception {
        String event = events.poll(12, TimeUnit.SECONDS);
        if (!expected.equals(event)) throw new Exception("Expected " + expected + ", got " + event);
    }

    private static void check(boolean ok, String operation) {
        if (!ok) throw new IllegalStateException(operation);
    }

    private void read(BluetoothGatt g, String service, String id, byte[] value) throws Exception {
        var c = g.getService(uuid(service)).getCharacteristic(uuid(id));
        check(g.readCharacteristic(c), "Could not read " + id);
        expect("read " + c.getUuid() + " 0 " + Arrays.toString(value));
    }

    private void subscribe(BluetoothGatt g, String id) throws Exception {
        var c = g.getService(uuid("FFF0")).getCharacteristic(uuid(id));
        check(g.setCharacteristicNotification(c, true), "Local subscription " + id);
        var descriptor = c.getDescriptor(uuid("2902"));
        check(g.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                == BluetoothStatusCodes.SUCCESS, "Remote subscription " + id);
        expect("subscribe " + c.getUuid() + " 0");
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        BluetoothGatt g = null;
        try {
            var adapter = getTargetContext().getSystemService(BluetoothManager.class).getAdapter();
            var scanner = adapter.getBluetoothLeScanner();
            var found = new CompletableFuture<BluetoothDevice>();
            var scan = new ScanCallback() {
                @Override public void onScanResult(int type, ScanResult r) {
                    if (ADDRESS.equals(r.getDevice().getAddress())) found.complete(r.getDevice());
                }
                @Override public void onScanFailed(int error) {
                    found.completeExceptionally(new IllegalStateException("Scan failed " + error));
                }
            };
            BluetoothDevice target;
            try {
                var filter = new ScanFilter.Builder().setDeviceName(NAME)
                        .setServiceUuid(new android.os.ParcelUuid(uuid("8018"))).build();
                scanner.startScan(List.of(filter), new ScanSettings.Builder()
                        .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scan);
                target = found.get(20, TimeUnit.SECONDS);
            } finally {
                scanner.stopScan(scan);
            }
            g = target.connectGatt(getTargetContext(), false, callbacks, BluetoothDevice.TRANSPORT_LE);
            expect("link 0 " + BluetoothProfile.STATE_CONNECTED);
            check(g.discoverServices(), "Service discovery"); expect("services 0");
            check(g.requestMtu(517), "MTU request"); expect("mtu 0 517");
            read(g, "180F", "2A19", new byte[] {61, 0, 0, 0});
            read(g, "180A", "2A26", "1.2.11".getBytes(StandardCharsets.US_ASCII));
            read(g, "FFF0", "FFF2", new byte[] {0x18, 0x03}); subscribe(g, "FFF2");
            read(g, "FFF0", "FFF3", new byte[0]); subscribe(g, "FFF3");
            int samples = fixture.equals("01") ? 15 : 7;
            for (int i = 1; i < samples; i++) {
                SystemClock.sleep(5000);
                byte sample = (byte) (fixture.equals("01") && i == 8 ? 60 : 61);
                read(g, "180F", "2A19", new byte[] {sample, 0, 0, 0});
            }
            g.disconnect(); expect("link 0 " + BluetoothProfile.STATE_DISCONNECTED);
            result.putString("verified", "Fixture " + fixture + ", " + samples
                    + " battery samples, firmware, vendor reads, subscriptions, disconnect");
            finish(Activity.RESULT_OK, result);
        } catch (Exception e) {
            result.putString("failure", e.toString());
            finish(Activity.RESULT_CANCELED, result);
        } finally {
            if (g != null) g.close();
        }
    }
}
