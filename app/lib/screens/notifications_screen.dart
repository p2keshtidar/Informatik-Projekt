import 'package:flutter/material.dart';

import '../api/api_client.dart';
import '../models/app_notification.dart';

class NotificationsScreen extends StatefulWidget {
  final ApiClient? api;

  const NotificationsScreen({super.key, this.api});

  @override
  State<NotificationsScreen> createState() => _NotificationsScreenState();
}

class _NotificationsScreenState extends State<NotificationsScreen> {
  late final ApiClient _api = widget.api ?? ApiClient();
  late Future<List<AppNotification>> _items = _api.notifications();

  Future<void> _open(AppNotification n) async {
    if (!n.read) await _api.markRead(n.id);
    if (!mounted) return;
    setState(() {
      _items = _api.notifications();
    });
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Benachrichtigungen')),
      body: FutureBuilder<List<AppNotification>>(
        future: _items,
        builder: (context, snapshot) {
          if (snapshot.connectionState != ConnectionState.done) {
            return const Center(child: CircularProgressIndicator());
          }
          if (snapshot.hasError) return Center(child: Text('${snapshot.error}'));
          final items = snapshot.data!;
          if (items.isEmpty) return const Center(child: Text('Keine Benachrichtigungen'));
          return ListView.separated(
            itemCount: items.length,
            separatorBuilder: (_, _) => const Divider(height: 1),
            itemBuilder: (context, i) {
              final n = items[i];
              final d = n.createdAt;
              return ListTile(
                leading: Icon(n.read ? Icons.notifications_none : Icons.notifications_active),
                title: Text(n.title,
                    style: TextStyle(fontWeight: n.read ? FontWeight.normal : FontWeight.bold)),
                subtitle: Text('${n.body}\n${d.day}.${d.month}.${d.year}'),
                isThreeLine: true,
                onTap: () => _open(n),
              );
            },
          );
        },
      ),
    );
  }
}
