import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:water_app_mobile/providers/auth_provider.dart';
import 'package:water_app_mobile/providers/dashboard_provider.dart';
import 'package:water_app_mobile/services/home_widget_service.dart';

/// The home-screen widget is native; what can go wrong on this side is what it
/// is told. It must get today's real numbers whenever the dashboard loads, a
/// water drink to log, and be wiped when the person signs out, or it would keep
/// showing (and logging for) an account that is no longer signed in.
void main() {
  late List<(String, Map<String, Object?>?)> calls;

  setUp(() {
    SharedPreferences.setMockInitialValues({});
    calls = [];
    HomeWidgetService.channelOverride = (method, args) async {
      calls.add((method, args));
      return null;
    };
  });

  tearDown(() => HomeWidgetService.channelOverride = null);

  Map<String, Object?> lastUpdate() =>
      calls.lastWhere((c) => c.$1 == 'update').$2!;

  group('payload', () {
    test('carries the numbers, the day on the phone and what to log', () {
      final p = HomeWidgetService.payload(
        consumedMl: 1250,
        targetMl: 2674,
        drinkId: 1,
        volumeMl: 250,
        now: DateTime(2026, 11, 28, 23, 59),
      );

      expect(p['consumedMl'], 1250);
      expect(p['targetMl'], 2674);
      expect(p['day'], '2026-11-28', reason: "the phone's own date");
      expect(p['drinkId'], 1);
      expect(p['volumeMl'], 250);
      expect(p['baseUrl'], isA<String>());
    });

    test(
      'hands over the words with the number left for the widget to fill',
      () {
        final p = HomeWidgetService.payload(
          consumedMl: 0,
          targetMl: 2000,
          drinkId: 1,
          volumeMl: 250,
        );

        // A tap changes the totals while the app is closed, so the widget
        // formats them itself: the template keeps its placeholder.
        expect(p['goalTemplate'], contains('{n}'));
        expect(p['title'], isNotEmpty);
        expect(p['unit'], isNotEmpty);
        expect(p['signInText'], isNotEmpty);
        expect(p['errorText'], isNotEmpty);
      },
    );
  });

  group('the channel', () {
    test(
      'a failing channel never throws into the screen that pushed',
      () async {
        HomeWidgetService.channelOverride = (_, _) async =>
            throw Exception('no widget host');

        await HomeWidgetService.update(
          consumedMl: 1,
          targetMl: 2,
          drinkId: 1,
          volumeMl: 250,
        );
        await HomeWidgetService.clear();
        expect(await HomeWidgetService.canPin(), isFalse);
        expect(await HomeWidgetService.requestPin(), isFalse);
      },
    );

    test('off Android it does nothing at all', () async {
      HomeWidgetService.channelOverride = null; // the test host is not Android

      await HomeWidgetService.update(
        consumedMl: 1,
        targetMl: 2,
        drinkId: 1,
        volumeMl: 250,
      );
      expect(await HomeWidgetService.isInstalled(), isFalse);
    });

    test('the pin answers come through as booleans', () async {
      HomeWidgetService.channelOverride = (method, _) async =>
          method == 'canPin' || method == 'requestPin';

      expect(await HomeWidgetService.canPin(), isTrue);
      expect(await HomeWidgetService.requestPin(), isTrue);
      expect(await HomeWidgetService.isInstalled(), isFalse);
    });
  });

  group('the dashboard pushes to it', () {
    String dashboard(int consumed, {List<int>? quick}) => jsonEncode({
      'consumed_ml': consumed,
      'hydration_ml': consumed,
      'target_ml': 2674,
      'hydration_percent': 0,
      'completed_goal': false,
      'logs_count': 1,
      'streak': 0,
      'recent_logs': const [],
      'popular_drinks': const [],
      'quick_volumes': ?quick,
    });

    const catalog = '''
    {"drinks": [
      {"id": 7, "name": "Coffee", "slug": "espresso", "category": "coffee",
       "hydration_multiplier": "0.60", "default_volumes": [100]},
      {"id": 1, "name": "Still water", "slug": "still-water", "category": "water",
       "hydration_multiplier": "1.00", "default_volumes": [250]}
    ]}''';

    Future<void> load({
      String catalogJson = catalog,
      List<int>? quick,
      int consumed = 1250,
    }) async {
      final client = MockClient((req) async {
        if (req.url.path.endsWith('/dashboard/today')) {
          return http.Response(dashboard(consumed, quick: quick), 200);
        }
        if (req.url.path.endsWith('/drinks')) {
          return http.Response(catalogJson, 200);
        }
        return http.Response('{}', 404);
      });
      await http.runWithClient(
        () => DashboardProvider().loadDashboard(),
        () => client,
      );
    }

    test('after a load, with the real totals and the water drink', () async {
      await load();

      final sent = lastUpdate();
      expect(sent['consumedMl'], 1250);
      expect(sent['targetMl'], 2674);
      expect(sent['drinkId'], 1, reason: 'still water, not the coffee');
      expect(sent['volumeMl'], 250);
    });

    test(
      'with no water drink known it sends 0, which hides the button',
      () async {
        await load(
          catalogJson:
              '{"drinks":[{"id":7,"name":"Coffee","slug":"espresso","hydration_multiplier":"0.6","default_volumes":[100]}]}',
        );

        expect(lastUpdate()['drinkId'], 0);
      },
    );

    test(
      'one tap adds 250, or the middle quick volume when 250 is not offered',
      () async {
        await load(quick: [100, 300, 500]);

        expect(lastUpdate()['volumeMl'], 300);
      },
    );

    test('a failed load sends nothing: the widget keeps what it had', () async {
      final client = MockClient((req) async => http.Response('{}', 500));
      await http.runWithClient(
        () => DashboardProvider().loadDashboard(),
        () => client,
      );

      expect(calls.where((c) => c.$1 == 'update'), isEmpty);
    });
  });

  group('signing out', () {
    test('logging out clears the widget', () async {
      final client = MockClient((req) async => http.Response('{}', 200));
      await http.runWithClient(() => AuthProvider().logout(), () => client);

      expect(calls.map((c) => c.$1), contains('clear'));
    });

    test('so does deleting the account', () async {
      final client = MockClient((req) async => http.Response('{}', 200));
      final ok = await http.runWithClient(
        () => AuthProvider().deleteAccount('secret'),
        () => client,
      );

      expect(ok, isTrue);
      expect(calls.map((c) => c.$1), contains('clear'));
    });

    test('a refused password leaves the widget alone', () async {
      final client = MockClient(
        (req) async => http.Response(
          jsonEncode({'message': 'The password is incorrect.'}),
          422,
        ),
      );
      final ok = await http.runWithClient(
        () => AuthProvider().deleteAccount('wrong'),
        () => client,
      );

      expect(ok, isFalse);
      expect(calls.map((c) => c.$1), isNot(contains('clear')));
    });
  });
}
