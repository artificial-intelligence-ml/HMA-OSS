package android.app;

import android.os.Binder;
import android.os.IBinder;
import android.os.IInterface;
import android.os.RemoteException;

@SuppressWarnings("unused")
public interface IUidObserver extends IInterface {

    void onUidGone(int uid, boolean disabled) throws RemoteException;

    void onUidActive(int uid) throws RemoteException;

    void onUidIdle(int uid, boolean disabled) throws RemoteException;

    void onUidStateChanged(int uid, int procState, long procStateSeq) throws RemoteException;

    void onUidStateChanged(int uid, int procState, long procStateSeq, int capability) throws RemoteException;

    void onUidCachedChanged(int uid, boolean cached) throws RemoteException;

    void onUidProcAdjChanged(int uid, int adj) throws RemoteException;

    abstract class Stub extends Binder implements IUidObserver {
        @Override
        public IBinder asBinder() {
            return this;
        }
    }
}
