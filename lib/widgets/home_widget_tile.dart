import 'dart:io' show Platform;

import 'package:easy_localization/easy_localization.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';

import '../services/home_widget_service.dart';

/// A row in the profile that puts the home-screen widget on the home screen.
///
/// Most people never open the launcher's widget list, so this is how they find
/// it. Android only: it renders nothing elsewhere.
class HomeWidgetTile extends StatefulWidget {
  const HomeWidgetTile({super.key});

  @override
  State<HomeWidgetTile> createState() => _HomeWidgetTileState();
}

class _HomeWidgetTileState extends State<HomeWidgetTile>
    with WidgetsBindingObserver {
  bool _installed = false;

  bool get _android => !kIsWeb && Platform.isAndroid;

  @override
  void initState() {
    super.initState();
    if (!_android) return;
    WidgetsBinding.instance.addObserver(this);
    _refresh();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  /// Back from the launcher's "add widget" prompt: look again.
  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) _refresh();
  }

  Future<void> _refresh() async {
    final installed = await HomeWidgetService.isInstalled();
    if (mounted && installed != _installed) {
      setState(() => _installed = installed);
    }
  }

  Future<void> _add() async {
    final placed = await HomeWidgetService.requestPin();
    if (!placed && mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            'Long-press your home screen, choose Widgets, then Water App.'.tr(),
          ),
        ),
      );
    }
    // The launcher answers after its own prompt; the lifecycle hook re-checks.
    _refresh();
  }

  @override
  Widget build(BuildContext context) {
    if (!_android) return const SizedBox.shrink();
    final cs = Theme.of(context).colorScheme;
    return Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        const Divider(height: 1),
        ListTile(
          leading: Icon(Icons.widgets_outlined, color: cs.primary),
          title: Text('Home screen widget'.tr()),
          subtitle: Text(
            _installed
                ? 'Already on your home screen'.tr()
                : "Today's total and a one-tap add button, right on your home screen."
                      .tr(),
          ),
          trailing: _installed ? Icon(Icons.check, color: cs.primary) : null,
          onTap: _installed ? null : _add,
        ),
      ],
    );
  }
}
