package me.aap.fermata.ui.fragment;

import android.view.KeyEvent;

/** Implemented by the projected dashboard. null preserves Fermata, false yields to the host. */
public interface DashboardInput {
	Boolean routeActivityKey(KeyEvent event);
	boolean captureHostBack();
}
