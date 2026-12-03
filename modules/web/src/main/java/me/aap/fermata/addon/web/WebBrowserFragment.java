package me.aap.fermata.addon.web;

import static android.os.Build.*;
import static me.aap.fermata.addon.web.FermataWebClient.isYoutubeUri;
import static me.aap.fermata.util.Utils.dynCtx;

import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.Resources;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.inputmethod.EditorInfo;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.appcompat.app.AlertDialog;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import me.aap.fermata.BuildConfig;
import me.aap.fermata.addon.web.input.ControllerSettings;
import me.aap.fermata.addon.web.input.ControllerSurface;
import me.aap.fermata.addon.AddonManager;
import me.aap.fermata.addon.web.yt.YoutubeFragment;
import me.aap.fermata.ui.activity.MainActivityDelegate;
import me.aap.fermata.ui.activity.MainActivityListener;
import me.aap.fermata.ui.activity.VoiceCommand;
import me.aap.fermata.ui.fragment.MainActivityFragment;
import me.aap.fermata.ui.fragment.NavBarMediator;
import me.aap.utils.function.BooleanConsumer;
import me.aap.utils.function.Supplier;
import me.aap.utils.log.Log;
import me.aap.utils.pref.BasicPreferenceStore;
import me.aap.utils.pref.PreferenceSet;
import me.aap.utils.pref.PreferenceStore;
import me.aap.utils.ui.UiUtils;
import me.aap.utils.ui.fragment.ActivityFragment;
import me.aap.utils.ui.menu.OverlayMenu;
import me.aap.utils.ui.menu.OverlayMenuItem;
import me.aap.utils.ui.view.FloatingButton;
import me.aap.utils.ui.view.NavBarView;
import me.aap.utils.ui.view.ToolBarView;

@Keep
@SuppressWarnings("unused")
public class WebBrowserFragment extends MainActivityFragment
		implements OverlayMenu.SelectionHandler, MainActivityListener {

	private boolean fullScreenOnResume;
	private static final String HOMECAR_WEB_STATE = "homecar.webview.state";
	@Nullable private View retainedHomeCarRoot;


	private static final NavBarMediator HOME_CAR_NAV_BAR = new NavBarMediator() {
		@Override
		public void enable(NavBarView nb, ActivityFragment f) {
			nb.removeAllViews();
			nb.setSize(0f);
			nb.setVisibility(View.GONE);
		}

		@Override
		public void disable(NavBarView nb) {
			nb.removeAllViews();
			nb.setSize(0f);
			nb.setVisibility(View.GONE);
		}
	};

	private static final FloatingButton.Mediator HOME_CAR_FLOATING_BUTTON =
			new FloatingButton.Mediator() {
				@Override
				public void enable(FloatingButton fb, ActivityFragment f) {
					fb.setVisibility(View.GONE);
				}

				@Override
				public void disable(FloatingButton fb) {
					FloatingButton.Mediator.super.disable(fb);
					fb.setVisibility(View.GONE);
				}
			};

	@Override
	public NavBarMediator getNavBarMediator() {
		if (BuildConfig.AUTO) return HOME_CAR_NAV_BAR;
		return super.getNavBarMediator();
	}

	@Override
	public FloatingButton.Mediator getFloatingButtonMediator() {
		if (BuildConfig.AUTO) return HOME_CAR_FLOATING_BUTTON;
		return super.getFloatingButtonMediator();
	}

	@Override
	public int getFragmentId() {
		return me.aap.fermata.R.id.web_browser_fragment;
	}

	@Nullable
	@Override
	public View onCreateView(
			@NonNull LayoutInflater inflater,
			@Nullable ViewGroup container,
			@Nullable Bundle savedInstanceState
	) {
		dynCtx(requireContext());
		if (BuildConfig.AUTO && retainedHomeCarRoot != null) {
			ViewParent parent = retainedHomeCarRoot.getParent();
			if (parent instanceof ViewGroup group) group.removeView(retainedHomeCarRoot);
			return retainedHomeCarRoot;
		}
		View root = inflater.inflate(R.layout.browser, container, false);
		if (BuildConfig.AUTO) retainedHomeCarRoot = root;
		return root;
	}

	@Override
	public void onViewCreated(
			@NonNull View view,
			@Nullable Bundle savedInstanceState
	) {
		WebBrowserAddon addon = getAddon();
		if (addon == null) return;

		Context ctx = view.getContext();

		FermataWebView webView =
				view.findViewById(R.id.browserWebView);

		ViewGroup fullScreenView =
				view.findViewById(R.id.browserFullScreenView);

		FermataWebClient webClient =
				new FermataWebClient();

		FermataChromeClient chromeClient =
				new FermataChromeClient(webView, fullScreenView);

		boolean reused = BuildConfig.AUTO && (webView.getAddon() != null);
		if (reused) {
			// The previous view was detached, not destroyed. No loadUrl():
			// dashboard DOM, session and WebSocket remain on this instance.
			addon.getPreferenceStore().addBroadcastListener(webView);
		} else {
			webView.init(addon, webClient, chromeClient);
			boolean restored = false;
			if (savedInstanceState != null) {
				Bundle state = savedInstanceState.getBundle(HOMECAR_WEB_STATE);
				if (state != null) restored = webView.restoreState(state) != null;
			}
			if (restored) {
				// Android restoreState restores history, not rendered DOM content.
				// An actual WebView reconstruction necessarily reconnects HA.
				webView.reload();
			} else {
				webView.loadUrl(BuildConfig.AUTO ? addon.getHomeUrl() : addon.getLastUrl());
			}
		}

		ImageButton settingsButton =
				view.findViewById(R.id.homeCarSettingsButton);
		ImageButton backButton = view.findViewById(R.id.homeCarBackButton);
		if (backButton != null) {
			backButton.setVisibility(View.GONE);
			MainActivityDelegate.getActivityDelegate(ctx).onSuccess(a ->
					backButton.setVisibility(a.isCarActivityNotMirror() ? View.VISIBLE : View.GONE));
			backButton.setOnClickListener(v -> {
				if (!onBackPressed()) {
					MainActivityDelegate.getActivityDelegate(v.getContext())
							.onSuccess(a -> a.getAppActivity().finish());
				}
			});
		}

		MainActivityDelegate
				.getActivityDelegate(ctx)
				.onSuccess(a -> {
					registerListeners(a);
					if (a.isCarActivityNotMirror() && view instanceof ControllerSurface surface && backButton != null) {
						surface.bind(webView, backButton::performClick);
					}

					if (!a.isCarActivityNotMirror() &&
							a.getAppActivity() instanceof Activity phoneActivity) {
						HomeCarUpdateChecker.check(phoneActivity, false);
					}

					if (settingsButton != null) {
						boolean inCar = a.isCarActivityNotMirror();
						settingsButton.setVisibility(inCar ? View.GONE : View.VISIBLE);

						if (!inCar) {
							settingsButton.setOnClickListener(v -> showHomeCarSettings());
						}
					}

					enforceHomeCarUi(a, true);
				});
	}

	private void enforceHomeCarUi(
			MainActivityDelegate a,
			boolean delayedPass
	) {
		if (!BuildConfig.AUTO) return;

		a.setBarsHidden(true);

		if (a.getToolBar() != null) {
			a.getToolBar().setVisibility(View.GONE);
		}

		if (a.getNavBar() != null) {
			a.getNavBar().setVisibility(View.GONE);
		}

		if (a.getControlPanel() != null) {
			a.getControlPanel().setVisibility(View.GONE);
		}

		if (a.getFloatingButton() != null) {
			a.getFloatingButton().setVisibility(View.GONE);
		}

		if (delayedPass) {
			a.postDelayed(() -> enforceHomeCarUi(a, false), 250);
		}
	}

	private void showHomeCarSettings() {
		WebBrowserAddon addon = getAddon();
		FermataWebView webView = getWebView();

		if ((addon == null) || (webView == null)) return;

		Context ctx = new androidx.appcompat.view.ContextThemeWrapper(requireContext(),
				androidx.appcompat.R.style.Theme_AppCompat_Dialog_Alert);

		EditText input = new EditText(ctx);
		input.setSingleLine(true);
		input.setSelectAllOnFocus(true);
		input.setInputType(
				InputType.TYPE_CLASS_TEXT |
				InputType.TYPE_TEXT_VARIATION_URI
		);
		input.setText(WebBrowserAddon.isWelcome(addon.getHomeUrl()) ? "" : addon.getHomeUrl());
		input.setHint("https://home.example.com/");
		input.setTextColor(0xffffffff);
		input.setHintTextColor(0xffa9b9ca);
		input.setImeOptions(EditorInfo.IME_ACTION_DONE);

		int pad = (int) (20 * ctx.getResources().getDisplayMetrics().density);

		LinearLayout box = new LinearLayout(ctx);
		box.setOrientation(LinearLayout.VERTICAL);
		box.setPadding(pad, 0, pad, 0);
		box.addView(input, new LinearLayout.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT));

		Button controller = new Button(ctx);
		controller.setText(R.string.homecar_vehicle_control);
		controller.setAllCaps(false);
		controller.setTextColor(0xffffffff);
		controller.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff28445b));
		controller.setOnClickListener(v -> ControllerSettings.show(ctx));
		box.addView(controller);
		Button companion = new Button(ctx);
		companion.setAllCaps(false);
		companion.setText("Companion — experimental");
		companion.setTextColor(0xffffffff);
		companion.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff28445b));
		companion.setOnClickListener(v -> CompanionPilot.show(requireActivity(), addon.getHomeUrl()));
		box.addView(companion);
		Button updateButton = new Button(ctx);
		updateButton.setText(R.string.home_car_check_updates);
		updateButton.setAllCaps(false);
		updateButton.setTextColor(0xffffffff);
		updateButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff28445b));
		box.addView(updateButton, new LinearLayout.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT));
		updateButton.setOnClickListener(v -> HomeCarUpdateChecker.check(requireActivity(), true));

		AlertDialog dialog = new AlertDialog.Builder(ctx)
				.setTitle(R.string.home_car_server_settings)
				.setMessage(R.string.home_car_server_message)
				.setView(box)
				.setNegativeButton(android.R.string.cancel, null)
				.setNeutralButton(
						R.string.home_car_server_reset,
						null
				)
				.setPositiveButton(
						R.string.home_car_server_save,
						null
				)
				.create();

		dialog.setOnShowListener(d -> {
			int actionColor = 0xFF8AB4F8;
			dialog.getButton(DialogInterface.BUTTON_POSITIVE).setTextColor(actionColor);
			dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setTextColor(actionColor);
			dialog.getButton(DialogInterface.BUTTON_NEGATIVE).setTextColor(actionColor);

			input.setOnEditorActionListener((v, actionId, event) -> {
				if ((actionId == EditorInfo.IME_ACTION_DONE)
						|| (actionId == EditorInfo.IME_ACTION_GO)
						|| (actionId == EditorInfo.IME_ACTION_SEND)) {
					dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
					return true;
				}

				return false;
			});

			dialog.getButton(DialogInterface.BUTTON_POSITIVE)
					.setOnClickListener(v -> {
						String raw = input.getText().toString().trim();

						if (raw.isEmpty()) {
							input.setError(
									ctx.getString(
											R.string.home_car_server_required
									)
							);
							return;
						}

						String url =
								WebBrowserAddon.normalizeHomeUrl(raw);

						Uri address = Uri.parse(url);
						if (address.getHost() == null || address.getHost().isEmpty() || address.getUserInfo() != null) {
							input.setError(ctx.getString(R.string.home_car_server_required));
							return;
						}
						addon.setHomeUrl(url);
						webView.loadUrl(url);

						Toast.makeText(
								ctx,
								R.string.home_car_server_saved,
								Toast.LENGTH_SHORT
						).show();

						dialog.dismiss();
					});

			dialog.getButton(DialogInterface.BUTTON_NEUTRAL)
					.setOnClickListener(v -> {
						addon.resetHomeUrl();
						String url = addon.getHomeUrl();
						input.setText("");
						webView.loadUrl(url);

						Toast.makeText(
								ctx,
								R.string.home_car_server_reset_done,
								Toast.LENGTH_SHORT
						).show();

						dialog.dismiss();
					});
		});

		dialog.show();
	}

	@Override
	public void onSaveInstanceState(@NonNull Bundle outState) {
		super.onSaveInstanceState(outState);
		FermataWebView current = getWebView();
		if (current == null) return;
		Bundle state = new Bundle();
		if (current.saveState(state) != null) outState.putBundle(HOMECAR_WEB_STATE, state);
	}

	@Override
	public void onDestroy() {
		// Do not retain an Activity Context beyond the Fragment lifetime.
		retainedHomeCarRoot = null;
		super.onDestroy();
	}

	@Override
	public void onDestroyView() {
		MainActivityDelegate
				.getActivityDelegate(requireContext())
				.onSuccess(this::unregisterListeners);

		super.onDestroyView();
	}

	@Override
	public void onRefresh(BooleanConsumer refreshing) {
		FermataWebView v = getWebView();

		if (v != null) {
			FermataWebClient c = v.getWebViewClient();

			if (c != null) {
				c.loading = refreshing;
				v.reload();
			}
		}
	}

	@Override
	public void onPause() {
		super.onPause();

		if (!BuildConfig.AUTO) return;

		FermataWebView v = getWebView();
		if (v == null) return;

		FermataChromeClient chrome =
				v.getWebChromeClient();

		if (chrome != null) {
			if (chrome.isFullScreen()) {
				chrome.exitFullScreen();
				fullScreenOnResume = true;
			} else {
				fullScreenOnResume = false;
			}
		}
	}

	@Override
	public void onResume() {
		super.onResume();

		if (BuildConfig.AUTO && fullScreenOnResume) {
			FermataWebView v = getWebView();

			if (v != null) {
				v.onResume();

				MainActivityDelegate
						.getActivityDelegate(getContext())
						.onSuccess(a -> a.post(() -> {
							FermataChromeClient chrome =
									v.getWebChromeClient();

							if (chrome != null) {
								chrome.enterFullScreen();
							}
						}));
			}
		}

		if (BuildConfig.AUTO) {
			MainActivityDelegate
					.getActivityDelegate(requireContext())
					.onSuccess(a -> enforceHomeCarUi(a, true));
		}
	}

	protected void registerListeners(MainActivityDelegate a) {
		a.addBroadcastListener(
				this,
				MainActivityListener.ACTIVITY_DESTROY
		);
	}

	protected void unregisterListeners(MainActivityDelegate a) {
		FermataWebView v = getWebView();
		WebBrowserAddon addon = getAddon();

		a.removeBroadcastListener(this);

		if ((addon != null) && (v != null)) {
			addon.getPreferenceStore()
					.removeBroadcastListener(v);
		}
	}

	@Override
	public void onActivityEvent(
			MainActivityDelegate a,
			long e
	) {
		if (e == ACTIVITY_DESTROY) {
			unregisterListeners(a);
		}
	}

	@Override
	public void setInput(Object input) {
		loadUrl(input.toString());
	}

	public void loadUrl(String url) {
		if (Uri.parse(url).getScheme() == null) {
			url = getSearchUrl() + url;
		}

		FermataWebView v = getWebView();

		if (v != null) {
			if (!(this instanceof YoutubeFragment)
					&& isYoutubeUri(Uri.parse(url))
					&& AddonManager.get().hasAddon(
							me.aap.fermata.R.id.youtube_fragment
					)) {

				String u = url;

				MainActivityDelegate
						.getActivityDelegate(requireContext())
						.onSuccess(a -> {
							if (a.showFragment(
									me.aap.fermata.R.id.youtube_fragment
							) instanceof YoutubeFragment f) {
								f.loadUrl(u);
							}
						});
			} else {
				v.loadUrl(url);
			}
		} else {
			WebBrowserAddon addon =
					AddonManager.get()
							.getAddon(WebBrowserAddon.class);

			if (addon != null) {
				addon.setLastUrl(url);
			}
		}
	}

	@Nullable
	public String getUrl() {
		WebView v = getWebView();
		return (v == null) ? null : v.getUrl();
	}

	@Override
	public boolean isRootPage() {
		FermataWebView v = getWebView();

		if ((v == null)
				|| (v.getWebChromeClient() == null)) {
			return true;
		}

		return !v.getWebChromeClient().isFullScreen()
				&& !v.canGoBack();
	}

	@Override
	public boolean onBackPressed() {
		FermataWebView v = getWebView();
		if (v == null) return false;

		FermataChromeClient chrome =
				v.getWebChromeClient();

		if ((chrome != null)
				&& chrome.isFullScreen()) {
			chrome.exitFullScreen();
			return true;
		}

		if (v.canGoBack()) {
			v.goBack();
			return true;
		}

		return false;
	}

	@Override
	public ToolBarView.Mediator getToolBarMediator() {
		if (BuildConfig.AUTO) {
			return ToolBarView.Mediator.Invisible.instance;
		}

		return WebToolBarMediator.getInstance();
	}

	@Nullable
	protected WebBrowserAddon getAddon() {
		return AddonManager.get()
				.getAddon(WebBrowserAddon.class);
	}

	@Nullable
	protected FermataWebView getWebView() {
		View v = getView();

		return (v != null)
				? v.findViewById(R.id.browserWebView)
				: null;
	}

	@Override
	public void contributeToNavBarMenu(
			OverlayMenu.Builder b
	) {
		if (BuildConfig.AUTO) return;

		WebBrowserAddon a = getAddon();
		FermataWebView v = getWebView();

		if ((a == null) || (v == null)) return;

		Context ctx = dynCtx(requireContext());
		Resources res = ctx.getResources();
		Resources.Theme theme = ctx.getTheme();

		b.addItem(
				me.aap.fermata.R.id.refresh,
				ResourcesCompat.getDrawable(
						res,
						me.aap.fermata.R.drawable.refresh,
						theme
				),
				res.getString(
						me.aap.fermata.R.string.refresh
				)
		).setHandler(this);

		if (isDesktopVersionSupported()) {
			b.addItem(
					R.id.desktop_version,
					ResourcesCompat.getDrawable(
							res,
							R.drawable.desktop,
							theme
					),
					res.getString(R.string.desktop_version)
			).setChecked(a.isDesktopVersion())
					.setHandler(this);
		}

		FermataChromeClient chrome =
				v.getWebChromeClient();

		if (chrome == null) return;

		if (!chrome.isFullScreen()) {
			if (chrome.canEnterFullScreen()) {
				b.addItem(
						R.id.fullscreen,
						ResourcesCompat.getDrawable(
								res,
								R.drawable.fullscreen,
								theme
						),
						res.getString(R.string.full_screen)
				).setHandler(this);
			}
		} else {
			b.addItem(
					R.id.fullscreen_exit,
					ResourcesCompat.getDrawable(
							res,
							R.drawable.fullscreen_exit,
							theme
					),
					res.getString(
							R.string.full_screen_exit
					)
			).setHandler(this);
		}

		b.addItem(
				me.aap.fermata.R.id.bookmarks,
				ResourcesCompat.getDrawable(
						res,
						me.aap.fermata.R.drawable.bookmark_filled,
						theme
				),
				res.getText(
						me.aap.fermata.R.string.bookmarks
				)
		).setSubmenu(this::bookmarksMenu);
	}

	protected boolean isDesktopVersionSupported() {
		return true;
	}

	@Override
	public boolean menuItemSelected(
			OverlayMenuItem item
	) {
		FermataWebView v = getWebView();
		if (v == null) return false;

		int id = item.getItemId();

		if (id == me.aap.fermata.R.id.refresh) {
			v.reload();
			return true;

		} else if (id == R.id.desktop_version) {
			WebBrowserAddon addon = getAddon();

			if (addon != null) {
				addon.setDesktopVersion(
						!addon.isDesktopVersion()
				);
			}

			return true;

		} else if (
				id == R.id.fullscreen
						|| id == R.id.fullscreen_exit
		) {
			FermataChromeClient chrome =
					v.getWebChromeClient();

			if (chrome == null) return false;

			if (id == R.id.fullscreen) {
				chrome.enterFullScreen();
			} else {
				chrome.exitFullScreen();
			}

			return true;
		}

		return false;
	}

	public void bookmarksMenu(
			OverlayMenu.Builder b
	) {
		WebBrowserAddon a = getAddon();
		if (a == null) return;

		b.addItem(
				me.aap.fermata.R.id.bookmark_create,
				me.aap.fermata.R.string.create_bookmark
		).setSubmenu(this::createBookmark);

		int i = 0;

		for (Map.Entry<String, String> e
				: a.getBookmarks().entrySet()) {

			b.addItem(
					UiUtils.getArrayItemId(i++),
					e.getValue()
			).setData(e.getKey())
					.setHandler(this::bookmarkSelected);
		}
	}

	private void createBookmark(
			OverlayMenu.Builder b
	) {
		FermataWebView v = getWebView();
		if (v == null) return;

		PreferenceStore store =
				new BasicPreferenceStore();

		PreferenceStore.Pref<Supplier<String>> name =
				PreferenceStore.Pref.s(
						"name",
						v.getTitle()
				);

		PreferenceStore.Pref<Supplier<String>> url =
				PreferenceStore.Pref.s(
						"url",
						v.getUrl()
				);

		PreferenceSet set = new PreferenceSet();

		set.addStringPref(o -> {
			o.store = store;
			o.pref = name;
			o.title =
					me.aap.fermata.R.string.bookmark_name;
		});

		set.addStringPref(o -> {
			o.store = store;
			o.pref = url;
			o.title = R.string.url;
		});

		set.addToMenu(b, true);

		b.setCloseHandlerHandler(m -> {
			WebBrowserAddon a = getAddon();

			if (a != null) {
				a.addBookmark(
						store.getStringPref(name),
						store.getStringPref(url)
				);
			}
		});
	}

	private boolean bookmarkSelected(
			OverlayMenuItem item
	) {
		if (item.isLongClick()) {
			String url = item.getData();

			item.getMenu().show(b ->
					b.addItem(
							me.aap.fermata.R.id.bookmark_remove,
							me.aap.fermata.R.string.remove_bookmark
					).setHandler(i -> {
						WebBrowserAddon a = getAddon();

						if (a != null) {
							a.removeBookmark(url);
						}

						return true;
					})
			);
		} else {
			loadUrl(item.getData());
		}

		return true;
	}

	@Override
	public boolean isVoiceCommandsSupported() {
		return !BuildConfig.AUTO;
	}

	@Override
	public void voiceCommand(VoiceCommand cmd) {
		String q = cmd.getQuery();

		if (cmd.isOpen()) {
			WebBrowserAddon a = getAddon();

			if (a != null) {
				for (Map.Entry<String, String> e
						: a.getBookmarks().entrySet()) {

					if (q.equalsIgnoreCase(e.getValue())) {
						loadUrl(e.getKey());
						return;
					}
				}
			}
		}

		try {
			var encoded =
					(VERSION.SDK_INT >= VERSION_CODES.TIRAMISU)
							? URLEncoder.encode(
									q,
									StandardCharsets.UTF_8
							)
							: URLEncoder.encode(
									q,
									"UTF-8"
							);

			loadUrl(getSearchUrl() + encoded);

		} catch (UnsupportedEncodingException ex) {
			Log.e(
					ex,
					"Failed to encode query ",
					q
			);
		}
	}

	protected String getSearchUrl() {
		return "https://www.google.com/search?q=";
	}
}
