package com.mmbox.xbrowser;

import android.content.Context;

import com.baidu.location.BDAbstractLocationListener;
import com.baidu.location.BDLocation;
import com.baidu.location.LocationClient;
import com.baidu.location.LocationClientOption;

/**
 * Created by pugq on 2/5/26.
 */

public class BaiduLocationManager extends BDAbstractLocationListener {
    private static BaiduLocationManager _instance;
    private double latitude;
    private double longitude;
    private LocationClient mLocationClient;
    private long lastUpdateTime = 0;
    private static long MAX_UPDATE_TIME = 3600_000L;

    public static BaiduLocationManager instance() {
        if (_instance == null) {
            synchronized (BaiduLocationManager.class) {
                if (_instance == null) {
                    _instance = new BaiduLocationManager();
                }
            }
        }
        return _instance;
    }

    public void setup(Context context) {
        try {
            LocationClient.setAgreePrivacy(true);
            mLocationClient = new LocationClient(context.getApplicationContext());
            mLocationClient.registerLocationListener(this);


            LocationClientOption option = new LocationClientOption();
            option.setLocationMode(LocationClientOption.LocationMode.Hight_Accuracy);
            option.setCoorType("bd09ll");
            option.setFirstLocType(LocationClientOption.FirstLocType.SPEED_IN_FIRST_LOC);
            option.setScanSpan(1000);
            option.setOpenGnss(true);
            option.setLocationNotify(true);
            option.setIgnoreKillProcess(false);
            option.SetIgnoreCacheException(false);
            option.setWifiCacheTimeOut(5 * 60 * 1000);
            option.setEnableSimulateGnss(false);
            option.setNeedNewVersionRgc(true);

            mLocationClient.setLocOption(option);


        } catch (Exception e) {
        }
    }

    @Override
    public void onLocDiagnosticMessage(int i, int i1, String s) {
        super.onLocDiagnosticMessage(i, i1, s);
    }

    @Override
    public void onReceiveVdrLocation(BDLocation bdLocation) {
        super.onReceiveVdrLocation(bdLocation);
    }

    @Override
    public void onConnectHotSpotMessage(String s, int i) {
        super.onConnectHotSpotMessage(s, i);
    }

    @Override
    public void onReceiveLocation(BDLocation location) {
        this.latitude = location.getLatitude();
        this.longitude = location.getLongitude();
        mLocationClient.stop();
        lastUpdateTime = System.currentTimeMillis();
    }

    public void sendGPS() {

    }


    public boolean startLocation() {
//        Context context = App.instance().application();
//        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
//                ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
//            return false;
//        }
//        long now = System.currentTimeMillis();
//        if (now - lastUpdateTime < MAX_UPDATE_TIME){
//            return true;
//        }
//        mLocationClient.start();
        return true;
    }


}
