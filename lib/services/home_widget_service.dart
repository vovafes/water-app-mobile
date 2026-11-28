import 'dart:io' show Platform;

import 'package:easy_localization/easy_localization.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

import 'api_service.dart';

/// The bridge to the Android home-screen widget (today's total and a one-tap
/// "+250 ml"). The widget is native; this only hands it numbers and the words
/// to show them with, in the language the app is currently in.
///
/// Everything here is a no-op off Android, and every failure is swallowed:
/// the widget is a convenience, and a broken one must never break the screen
/// that happened to push to it.
class HomeWidgetService {
  HomeWidgetService._();

  static const _channel = MethodChannel('water_app/home_widget');

  /// Stands in for the platform channel in tests.
  @visibleForTesting
  static Future<Object?> Function(String method, Map<String, Object?>? args)?
  channelOverride;

  static bool get _supported =>
      channelOverride != null || (!kIsWeb && Platform.isAndroid);

  static Future<T?> _call<T>(
    String method, [
    Map<String, Object?>? args,
  ]) async {
    if (!_supported) return null;
    try {
      final override = channelOverride;
      final Object? result = override != null
          ? await override(method, args)
          : await _channel.invokeMethod<Object?>(method, args);
      return result as T?;
    } catch (_) {
      return null;
    }
  }

  /// What the widget needs to draw today and to log a glass by itself.
  ///
  /// [drinkId] is the water drink (0 when it is not known yet, which hides
  /// the button); [volumeMl] is what one tap adds. The words are translated
  /// here so the widget agrees with the app, not with the system language.
  @visibleForTesting
  static Map<String, Object?> payload({
    required double consumedMl,
    required double targetMl,
    required int drinkId,
    required int volumeMl,
    DateTime? now,
  }) {
    // By hand: DateFormat needs locale data to be loaded first, and a failure
    // here must not be able to reach the screen that pushed.
    final t = now ?? DateTime.now();
    final day =
        '${t.year.toString().padLeft(4, '0')}-'
        '${t.month.toString().padLeft(2, '0')}-'
        '${t.day.toString().padLeft(2, '0')}';
    return {
      'consumedMl': consumedMl,
      'targetMl': targetMl,
      'day': day,
      'drinkId': drinkId,
      'volumeMl': volumeMl,
      'baseUrl': ApiService.baseUrl,
      'lang': ApiService.languageCode,
      'title': 'Today'.tr(),
      // The widget fills {n} itself, because a tap changes the numbers when
      // the app is not running.
      'goalTemplate': 'of {n} ml'.tr(namedArgs: {'n': '{n}'}),
      'unit': 'ml'.tr(),
      'signInText': 'Open Water App to sign in'.tr(),
      'errorText': "Couldn't add. Open the app.".tr(),
    };
  }

  /// Pushes today's numbers. Call whenever the dashboard has loaded.
  static Future<void> update({
    required double consumedMl,
    required double targetMl,
    required int drinkId,
    required int volumeMl,
  }) async {
    if (!_supported) return;
    try {
      await _call<void>(
        'update',
        payload(
          consumedMl: consumedMl,
          targetMl: targetMl,
          drinkId: drinkId,
          volumeMl: volumeMl,
        ),
      );
    } catch (_) {
      // See the class comment: the widget must never break its caller.
    }
  }

  /// Forgets everything. Sign-out and account deletion call this, so a widget
  /// left on the home screen stops showing (and stops being able to log for)
  /// a person who is no longer signed in.
  static Future<void> clear() => _call<void>('clear');

  /// Whether the launcher lets an app offer to place the widget.
  static Future<bool> canPin() async => await _call<bool>('canPin') ?? false;

  /// Whether the widget is already on a home screen.
  static Future<bool> isInstalled() async =>
      await _call<bool>('isInstalled') ?? false;

  /// Asks the launcher to place the widget (the system shows its own prompt).
  /// False when it cannot, so the caller can explain how to add it by hand.
  static Future<bool> requestPin() async =>
      await _call<bool>('requestPin') ?? false;
}
