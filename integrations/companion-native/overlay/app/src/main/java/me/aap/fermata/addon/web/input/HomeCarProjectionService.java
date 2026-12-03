package me.aap.fermata.addon.web.input;

import com.google.android.apps.auto.sdk.CarActivity;
import com.google.android.apps.auto.sdk.CarActivityService;

/** Experimental legacy projection adapter, disabled by default. */
public final class HomeCarProjectionService extends CarActivityService {
    @Override public Class<? extends CarActivity> getCarActivity() {
        return HomeCarProjectionActivity.class;
    }
}
