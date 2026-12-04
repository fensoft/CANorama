package com.qf.vehicle.entity;

import android.os.Parcel;
import android.os.Parcelable;

/* JADX INFO: loaded from: classes2.dex */
public class RadarState implements Parcelable {
    public static final Parcelable.Creator<RadarState> CREATOR = new Parcelable.Creator<RadarState>() { // from class: com.qf.vehicle.entity.RadarState.1
        /* JADX WARN: Can't rename method to resolve collision */
        @Override // android.os.Parcelable.Creator
        public RadarState createFromParcel(Parcel parcel) {
            return new RadarState(parcel);
        }

        /* JADX WARN: Can't rename method to resolve collision */
        @Override // android.os.Parcelable.Creator
        public RadarState[] newArray(int i) {
            return new RadarState[i];
        }
    };
    public int mLeftBack1Distance;
    public byte mLeftBack1Level;
    public int mLeftBack2Distance;
    public byte mLeftBack2Level;
    public int mLeftBack3Distance;
    public byte mLeftBack3Level;
    public int mLeftFront1Distance;
    public byte mLeftFront1Level;
    public int mLeftFront2Distance;
    public byte mLeftFront2Level;
    public int mLeftFront3Distance;
    public byte mLeftFront3Level;
    public int mLeftSide1Distance;
    public byte mLeftSide1Level;
    public int mLeftSide2Distance;
    public byte mLeftSide2Level;
    public int mLeftSide3Distance;
    public byte mLeftSide3Level;
    public int mLeftSide4Distance;
    public byte mLeftSide4Level;
    public int mRightBack1Distance;
    public byte mRightBack1Level;
    public int mRightBack2Distance;
    public byte mRightBack2Level;
    public int mRightBack3Distance;
    public byte mRightBack3Level;
    public int mRightFront1Distance;
    public byte mRightFront1Level;
    public int mRightFront2Distance;
    public byte mRightFront2Level;
    public int mRightFront3Distance;
    public byte mRightFront3Level;
    public int mRightSide1Distance;
    public byte mRightSide1Level;
    public int mRightSide2Distance;
    public byte mRightSide2Level;
    public int mRightSide3Distance;
    public byte mRightSide3Level;
    public int mRightSide4Distance;
    public byte mRightSide4Level;
    public byte mState;

    public interface RadarType {
        public static final byte Back = 2;
        public static final byte BothFrontBack = 3;
        public static final byte Front = 1;
    }

    @Override // android.os.Parcelable
    public int describeContents() {
        return 0;
    }

    public RadarState() {
        this.mLeftFront1Level = (byte) -1;
        this.mLeftFront2Level = (byte) -1;
        this.mLeftFront3Level = (byte) -1;
        this.mRightFront1Level = (byte) -1;
        this.mRightFront2Level = (byte) -1;
        this.mRightFront3Level = (byte) -1;
        this.mLeftFront1Distance = -1;
        this.mLeftFront2Distance = -1;
        this.mLeftFront3Distance = -1;
        this.mRightFront1Distance = -1;
        this.mRightFront2Distance = -1;
        this.mRightFront3Distance = -1;
        this.mLeftBack1Level = (byte) -1;
        this.mLeftBack2Level = (byte) -1;
        this.mLeftBack3Level = (byte) -1;
        this.mRightBack1Level = (byte) -1;
        this.mRightBack2Level = (byte) -1;
        this.mRightBack3Level = (byte) -1;
        this.mLeftBack1Distance = -1;
        this.mLeftBack2Distance = -1;
        this.mLeftBack3Distance = -1;
        this.mRightBack1Distance = -1;
        this.mRightBack2Distance = -1;
        this.mRightBack3Distance = -1;
        this.mLeftSide1Level = (byte) -1;
        this.mLeftSide2Level = (byte) -1;
        this.mLeftSide3Level = (byte) -1;
        this.mLeftSide4Level = (byte) -1;
        this.mRightSide1Level = (byte) -1;
        this.mRightSide2Level = (byte) -1;
        this.mRightSide3Level = (byte) -1;
        this.mRightSide4Level = (byte) -1;
        this.mLeftSide1Distance = -1;
        this.mLeftSide2Distance = -1;
        this.mLeftSide3Distance = -1;
        this.mLeftSide4Distance = -1;
        this.mRightSide1Distance = -1;
        this.mRightSide2Distance = -1;
        this.mRightSide3Distance = -1;
        this.mRightSide4Distance = -1;
    }

    @Override // android.os.Parcelable
    public void writeToParcel(Parcel parcel, int i) {
        parcel.writeByte(this.mState);
        parcel.writeByte(this.mLeftFront1Level);
        parcel.writeByte(this.mLeftFront2Level);
        parcel.writeByte(this.mLeftFront3Level);
        parcel.writeByte(this.mRightFront1Level);
        parcel.writeByte(this.mRightFront2Level);
        parcel.writeByte(this.mRightFront3Level);
        parcel.writeInt(this.mLeftFront1Distance);
        parcel.writeInt(this.mLeftFront2Distance);
        parcel.writeInt(this.mLeftFront3Distance);
        parcel.writeInt(this.mRightFront1Distance);
        parcel.writeInt(this.mRightFront2Distance);
        parcel.writeInt(this.mRightFront3Distance);
        parcel.writeByte(this.mLeftBack1Level);
        parcel.writeByte(this.mLeftBack2Level);
        parcel.writeByte(this.mLeftBack3Level);
        parcel.writeByte(this.mRightBack1Level);
        parcel.writeByte(this.mRightBack2Level);
        parcel.writeByte(this.mRightBack3Level);
        parcel.writeInt(this.mLeftBack1Distance);
        parcel.writeInt(this.mLeftBack2Distance);
        parcel.writeInt(this.mLeftBack3Distance);
        parcel.writeInt(this.mRightBack1Distance);
        parcel.writeInt(this.mRightBack2Distance);
        parcel.writeInt(this.mRightBack3Distance);
        parcel.writeByte(this.mLeftSide1Level);
        parcel.writeByte(this.mLeftSide2Level);
        parcel.writeByte(this.mLeftSide3Level);
        parcel.writeByte(this.mLeftSide4Level);
        parcel.writeByte(this.mRightSide1Level);
        parcel.writeByte(this.mRightSide2Level);
        parcel.writeByte(this.mRightSide3Level);
        parcel.writeByte(this.mRightSide4Level);
        parcel.writeInt(this.mLeftSide1Distance);
        parcel.writeInt(this.mLeftSide2Distance);
        parcel.writeInt(this.mLeftSide3Distance);
        parcel.writeInt(this.mLeftSide4Distance);
        parcel.writeInt(this.mRightSide1Distance);
        parcel.writeInt(this.mRightSide2Distance);
        parcel.writeInt(this.mRightSide3Distance);
        parcel.writeInt(this.mRightSide4Distance);
    }

    private RadarState(Parcel parcel) {
        this.mLeftFront1Level = (byte) -1;
        this.mLeftFront2Level = (byte) -1;
        this.mLeftFront3Level = (byte) -1;
        this.mRightFront1Level = (byte) -1;
        this.mRightFront2Level = (byte) -1;
        this.mRightFront3Level = (byte) -1;
        this.mLeftFront1Distance = -1;
        this.mLeftFront2Distance = -1;
        this.mLeftFront3Distance = -1;
        this.mRightFront1Distance = -1;
        this.mRightFront2Distance = -1;
        this.mRightFront3Distance = -1;
        this.mLeftBack1Level = (byte) -1;
        this.mLeftBack2Level = (byte) -1;
        this.mLeftBack3Level = (byte) -1;
        this.mRightBack1Level = (byte) -1;
        this.mRightBack2Level = (byte) -1;
        this.mRightBack3Level = (byte) -1;
        this.mLeftBack1Distance = -1;
        this.mLeftBack2Distance = -1;
        this.mLeftBack3Distance = -1;
        this.mRightBack1Distance = -1;
        this.mRightBack2Distance = -1;
        this.mRightBack3Distance = -1;
        this.mLeftSide1Level = (byte) -1;
        this.mLeftSide2Level = (byte) -1;
        this.mLeftSide3Level = (byte) -1;
        this.mLeftSide4Level = (byte) -1;
        this.mRightSide1Level = (byte) -1;
        this.mRightSide2Level = (byte) -1;
        this.mRightSide3Level = (byte) -1;
        this.mRightSide4Level = (byte) -1;
        this.mLeftSide1Distance = -1;
        this.mLeftSide2Distance = -1;
        this.mLeftSide3Distance = -1;
        this.mLeftSide4Distance = -1;
        this.mRightSide1Distance = -1;
        this.mRightSide2Distance = -1;
        this.mRightSide3Distance = -1;
        this.mRightSide4Distance = -1;
        this.mState = parcel.readByte();
        this.mLeftFront1Level = parcel.readByte();
        this.mLeftFront2Level = parcel.readByte();
        this.mLeftFront3Level = parcel.readByte();
        this.mRightFront1Level = parcel.readByte();
        this.mRightFront2Level = parcel.readByte();
        this.mRightFront3Level = parcel.readByte();
        this.mLeftFront1Distance = parcel.readInt();
        this.mLeftFront2Distance = parcel.readInt();
        this.mLeftFront3Distance = parcel.readInt();
        this.mRightFront1Distance = parcel.readInt();
        this.mRightFront2Distance = parcel.readInt();
        this.mRightFront3Distance = parcel.readInt();
        this.mLeftBack1Level = parcel.readByte();
        this.mLeftBack2Level = parcel.readByte();
        this.mLeftBack3Level = parcel.readByte();
        this.mRightBack1Level = parcel.readByte();
        this.mRightBack2Level = parcel.readByte();
        this.mRightBack3Level = parcel.readByte();
        this.mLeftBack1Distance = parcel.readInt();
        this.mLeftBack2Distance = parcel.readInt();
        this.mLeftBack3Distance = parcel.readInt();
        this.mRightBack1Distance = parcel.readInt();
        this.mRightBack2Distance = parcel.readInt();
        this.mRightBack3Distance = parcel.readInt();
        this.mLeftSide1Level = parcel.readByte();
        this.mLeftSide2Level = parcel.readByte();
        this.mLeftSide3Level = parcel.readByte();
        this.mLeftSide4Level = parcel.readByte();
        this.mRightSide1Level = parcel.readByte();
        this.mRightSide2Level = parcel.readByte();
        this.mRightSide3Level = parcel.readByte();
        this.mRightSide4Level = parcel.readByte();
        this.mLeftSide1Distance = parcel.readInt();
        this.mLeftSide2Distance = parcel.readInt();
        this.mLeftSide3Distance = parcel.readInt();
        this.mLeftSide4Distance = parcel.readInt();
        this.mRightSide1Distance = parcel.readInt();
        this.mRightSide2Distance = parcel.readInt();
        this.mRightSide3Distance = parcel.readInt();
        this.mRightSide4Distance = parcel.readInt();
    }

    public static boolean isRadarStatusNotEquals(RadarState radarState, RadarState radarState2) {
        if (radarState == null || radarState2 == null) {
            return false;
        }
        return (radarState.mLeftFront1Level == radarState2.mLeftFront1Level && radarState.mLeftFront2Level == radarState2.mLeftFront2Level && radarState.mLeftFront3Level == radarState2.mLeftFront3Level && radarState.mRightFront3Level == radarState2.mRightFront3Level && radarState.mRightFront2Level == radarState2.mRightFront2Level && radarState.mRightFront1Level == radarState2.mRightFront1Level && radarState.mLeftBack1Level == radarState2.mLeftBack1Level && radarState.mLeftBack2Level == radarState2.mLeftBack2Level && radarState.mLeftBack3Level == radarState2.mLeftBack3Level && radarState.mRightBack3Level == radarState2.mRightBack3Level && radarState.mRightBack2Level == radarState2.mRightBack2Level && radarState.mRightBack1Level == radarState2.mRightBack1Level && radarState.mLeftFront1Distance == radarState2.mLeftFront1Distance && radarState.mLeftFront2Distance == radarState2.mLeftFront2Distance && radarState.mLeftFront3Distance == radarState2.mLeftFront3Distance && radarState.mRightFront3Distance == radarState2.mRightFront3Distance && radarState.mRightFront2Distance == radarState2.mRightFront2Distance && radarState.mRightFront1Distance == radarState2.mRightFront1Distance && radarState.mLeftBack1Distance == radarState2.mLeftBack1Distance && radarState.mLeftBack2Distance == radarState2.mLeftBack2Distance && radarState.mLeftBack3Distance == radarState2.mLeftBack3Distance && radarState.mRightBack3Distance == radarState2.mRightBack3Distance && radarState.mRightBack2Distance == radarState2.mRightBack2Distance && radarState.mRightBack1Distance == radarState2.mRightBack1Distance && radarState.mLeftSide1Level == radarState2.mLeftSide1Level && radarState.mLeftSide2Level == radarState2.mLeftSide2Level && radarState.mLeftSide3Level == radarState2.mLeftSide3Level && radarState.mLeftSide4Level == radarState2.mLeftSide4Level && radarState.mRightSide1Level == radarState2.mRightSide1Level && radarState.mRightSide2Level == radarState2.mRightSide2Level && radarState.mRightSide3Level == radarState2.mRightSide3Level && radarState.mRightSide4Level == radarState2.mRightSide4Level && radarState.mLeftSide1Distance == radarState2.mLeftSide1Distance && radarState.mLeftSide2Distance == radarState2.mLeftSide2Distance && radarState.mLeftSide3Distance == radarState2.mLeftSide3Distance && radarState.mLeftSide4Distance == radarState2.mLeftSide4Distance && radarState.mRightSide1Distance == radarState2.mRightSide1Distance && radarState.mRightSide2Distance == radarState2.mRightSide2Distance && radarState.mRightSide3Distance == radarState2.mRightSide3Distance && radarState.mRightSide4Distance == radarState2.mRightSide4Distance) ? false : true;
    }

    public String toString() {
        return "Radar: å·¦å‰1:" + ((int) this.mLeftFront1Level) + " å·¦å‰2:" + ((int) this.mLeftFront2Level) + " å·¦å‰3:" + ((int) this.mLeftFront3Level) + " å³å‰3:" + ((int) this.mRightFront3Level) + " å³å‰2:" + ((int) this.mRightFront2Level) + " å³å‰1:" + ((int) this.mRightFront1Level) + " å·¦åŽ1:" + ((int) this.mLeftBack1Level) + " å·¦åŽ2:" + ((int) this.mLeftBack2Level) + " å·¦åŽ3:" + ((int) this.mLeftBack3Level) + " å³åŽ3:" + ((int) this.mRightBack3Level) + " å³åŽ2:" + ((int) this.mRightBack2Level) + " å³åŽ1:" + ((int) this.mRightBack1Level);
    }
}
