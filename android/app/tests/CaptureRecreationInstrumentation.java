package com.fensoft.c4.recreationtest;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.database.DatabaseErrorHandler;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.UUID;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Real activity recreation during a purge; all destructive SQL uses a private fixture DB. */
public final class CaptureRecreationInstrumentation extends Instrumentation {
    private static final String TARGET = "com.fensoft.c4";
    private final AtomicReference<Activity> latest = new AtomicReference<>();
    private final AtomicReference<Throwable> lifecycleError = new AtomicReference<>();
    private final CountDownLatch releaseTransfer = new CountDownLatch(1);
    private Class<?> mainClass;
    private Object fixtureStore;
    private SQLiteDatabase fixtureDatabase;
    private File fixtureDirectory;
    private final Map<Activity,Object> originalStores = new IdentityHashMap<>();

    private static final class IsolatedDatabaseContext extends ContextWrapper {
        private final File directory;
        IsolatedDatabaseContext(Context base, File directory) { super(base); this.directory = directory; }
        @Override public Context getApplicationContext() { return this; }
        @Override public File getDatabasePath(String name) { return new File(directory, name); }
        @Override public SQLiteDatabase openOrCreateDatabase(String name, int mode, SQLiteDatabase.CursorFactory factory) {
            return SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name), factory);
        }
        @Override public SQLiteDatabase openOrCreateDatabase(String name, int mode, SQLiteDatabase.CursorFactory factory, DatabaseErrorHandler handler) {
            return SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name).getPath(), factory, handler);
        }
    }

    private Field field(Class<?> type, String name) throws Exception {
        Field value = type.getDeclaredField(name); value.setAccessible(true); return value;
    }
    private Method method(Class<?> type, String name, Class<?>... parameters) throws Exception {
        Method value = type.getDeclaredMethod(name, parameters); value.setAccessible(true); return value;
    }
    private void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    private void main(Runnable work) {
        AtomicReference<Throwable> error = new AtomicReference<>();
        runOnMainSync(() -> { try { work.run(); } catch (Throwable failure) { error.set(failure); } });
        if (error.get() != null) throw new AssertionError(error.get());
    }
    private View find(View view, String description) {
        if (description.equals(String.valueOf(view.getContentDescription()))) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = find(group.getChildAt(i), description); if (result != null) return result;
            }
        }
        return null;
    }

    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }
    @Override public void callActivityOnCreate(Activity activity, Bundle state) {
        super.callActivityOnCreate(activity, state);
        if (mainClass != null && mainClass.isInstance(activity) && fixtureStore != null) {
            try {
                originalStores.put(activity, field(mainClass, "vehicleStore").get(activity));
                field(mainClass, "vehicleStore").set(activity, fixtureStore);
                field(mainClass, "page").set(activity, "CAN logger");
                method(mainClass, "showScreen").invoke(activity);
            } catch (Throwable failure) { lifecycleError.set(failure); }
        }
    }
    @Override public void callActivityOnResume(Activity activity) {
        super.callActivityOnResume(activity);
        if (mainClass != null && mainClass.isInstance(activity)) latest.set(activity);
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        String report = null;
        int exit = Activity.RESULT_CANCELED;
        Thread transfer = null;
        Object gate = null;
        Field sessionField = null, statusField = null;
        long priorSession = 0;
        String priorStatus = null;
        boolean globalsSaved = false;
        AtomicReference<Throwable> transferError = new AtomicReference<>();
        try {
            mainClass = Class.forName(TARGET + ".MainActivity");
            Class<?> storeClass = Class.forName(TARGET + ".VehicleStore");
            Class<?> serviceClass = Class.forName(TARGET + ".SimulationService");
            Class<?> gateClass = Class.forName(TARGET + ".CaptureUploadGate");
            Class<?> transferClass = Class.forName(TARGET + ".CaptureUploadGate$Transfer");
            fixtureDirectory = new File(getTargetContext().getCacheDir(), "capture-recreation-" + UUID.randomUUID());
            check(fixtureDirectory.mkdir(), "Cannot create isolated fixture directory");
            fixtureStore = storeClass.getConstructor(Context.class).newInstance(new IsolatedDatabaseContext(getTargetContext(), fixtureDirectory));
            fixtureDatabase = (SQLiteDatabase) storeClass.getMethod("getWritableDatabase").invoke(fixtureStore);
            check(new File(fixtureDatabase.getPath()).getCanonicalFile().getParentFile().equals(fixtureDirectory.getCanonicalFile()),
                    "Refusing destructive test outside isolated fixture directory");
            // Negative IDs cannot match a real AUTOINCREMENT capture session.
            fixtureDatabase.execSQL("INSERT INTO can_sessions(id,started) VALUES(-870000001,1)");
            fixtureDatabase.execSQL("INSERT INTO can_entries(id,session,time,bus,kind,body) VALUES(-870000001,-870000001,1,'test','marker','isolated recreation fixture')");
            Activity original = startActivitySync(new Intent().setClassName(TARGET, TARGET + ".MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitForIdleSync();
            check(lifecycleError.get() == null, "Cannot inject isolated store: " + lifecycleError.get());
            check(field(mainClass, "vehicleStore").get(original) == fixtureStore, "Original activity must use fixture database");
            sessionField = field(serviceClass, "captureSession");
            statusField = field(serviceClass, "captureSyncStatus");
            priorSession = sessionField.getLong(null); priorStatus = (String) statusField.get(null); globalsSaved = true;
            // Never expose a fixture session ID to the acquisition service.
            sessionField.setLong(null, 0);
            gate = field(gateClass, "SHARED").get(null);
            Field cancelling = field(gateClass, "cancelling");
            check(!cancelling.getBoolean(gate), "Another capture operation already owns shared gate");
            CountDownLatch transferEntered = new CountDownLatch(1);
            Object simulatedTransfer = Proxy.newProxyInstance(transferClass.getClassLoader(), new Class<?>[]{transferClass}, (proxy, invoked, args) -> {
                transferEntered.countDown();
                if (!releaseTransfer.await(20, TimeUnit.SECONDS)) throw new AssertionError("Timed out waiting to release simulated transfer");
                return true;
            });
            Method performTransfer = method(gateClass, "transfer", transferClass);
            final Object sharedGate = gate;
            transfer = new Thread(() -> { try { performTransfer.invoke(sharedGate, simulatedTransfer); } catch (Throwable failure) { transferError.set(failure); } }, "recreation-held-transfer");
            transfer.start();
            check(transferEntered.await(5, TimeUnit.SECONDS), "Simulated transfer did not acquire shared gate");
            Method mutate = method(mainClass, "mutateCaptures", boolean.class);
            main(() -> { try { mutate.invoke(original, true); } catch (Exception failure) { throw new AssertionError(failure); } });
            for (int i = 0; i < 50 && !cancelling.getBoolean(gate); i++) SystemClock.sleep(50);
            check(cancelling.getBoolean(gate), "Purge did not wait for held transfer");
            check(DatabaseUtils.queryNumEntries(fixtureDatabase, "can_entries") == 1, "Fixture erased before transfer released");
            main(original::recreate);
            for (int i = 0; i < 50 && (latest.get() == null || latest.get() == original); i++) SystemClock.sleep(100);
            Activity recreated = latest.get();
            check(recreated != null && recreated != original, "Activity did not really recreate");
            waitForIdleSync();
            check(lifecycleError.get() == null, "Recreated activity injection failed: " + lifecycleError.get());
            check(field(mainClass, "vehicleStore").get(recreated) == fixtureStore, "Recreated activity must use fixture database");
            check(cancelling.getBoolean(gate), "Transfer must still hold purge during recreation assertion");
            // RED stops here before any potentially unsafe start click. On GREEN,
            // the guarded real UI action must leave the session and database alone.
            check(field(mainClass, "mutatingCaptures").getBoolean(recreated), "Recreated activity lost busy purge state while shared gate is still cancelling");
            main(() -> {
                View start = find(recreated.getWindow().getDecorView(), "Démarrer la capture");
                check(start != null, "Missing real start-capture control after recreation");
                check(start.performClick(), "Cannot click start-capture control");
            });
            check(sessionField.getLong(null) == 0, "Recreated activity started a capture during purge");
            check(DatabaseUtils.queryNumEntries(fixtureDatabase, "can_sessions") == 1, "Start click created a session during purge");
            releaseTransfer.countDown(); transfer.join(5000);
            check(!transfer.isAlive() && transferError.get() == null, "Simulated transfer did not exit cleanly: " + transferError.get());
            for (int i = 0; i < 100 && field(mainClass, "mutatingCaptures").getBoolean(original); i++) SystemClock.sleep(50);
            waitForIdleSync();
            check(!field(mainClass, "mutatingCaptures").getBoolean(recreated), "Busy state did not clear after purge");
            check(DatabaseUtils.queryNumEntries(fixtureDatabase, "can_entries") == 0, "Purge did not delete isolated entries after release");
            check(DatabaseUtils.queryNumEntries(fixtureDatabase, "can_sessions") == 0, "Purge did not delete isolated sessions after release");
            report = "PASS real recreation preserves pending purge, start capture refused, isolated SQL purge completes\n";
            exit = Activity.RESULT_OK;
        } catch (Throwable failure) { report = "FAIL capture recreation: " + failure + "\n"; }
        finally {
            releaseTransfer.countDown();
            try {
                if (transfer != null) transfer.join(5000);
                if (mainClass != null) {
                    // Await the old activity's worker too: on RED the recreated
                    // activity incorrectly reports idle before that worker exits.
                    for (Activity activity : originalStores.keySet()) {
                        for (int i = 0; i < 100 && field(mainClass, "mutatingCaptures").getBoolean(activity); i++) SystemClock.sleep(50);
                        check(!field(mainClass, "mutatingCaptures").getBoolean(activity), "Purge worker did not exit before cleanup");
                    }
                    waitForIdleSync();
                    main(() -> {
                        try { for (Map.Entry<Activity,Object> entry : originalStores.entrySet()) field(mainClass, "vehicleStore").set(entry.getKey(), entry.getValue()); }
                        catch (Exception failure) { throw new AssertionError(failure); }
                    });
                }
                if (globalsSaved) { sessionField.setLong(null, priorSession); statusField.set(null, priorStatus); }
                if (fixtureStore != null) fixtureStore.getClass().getMethod("close").invoke(fixtureStore);
                if (fixtureDirectory != null) {
                    SQLiteDatabase.deleteDatabase(new File(fixtureDirectory, "vehicle.db"));
                    fixtureDirectory.delete();
                    check(!fixtureDirectory.exists(), "Isolated fixture directory was not removed");
                }
            } catch (Throwable cleanupFailure) { report += "FAIL cleanup: " + cleanupFailure + "\n"; exit = Activity.RESULT_CANCELED; }
        }
        result.putString("stream", report); finish(exit, result);
    }
}
