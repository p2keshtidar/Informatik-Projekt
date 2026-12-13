import 'package:flutter/material.dart';

import '../l10n/strings.dart';
import '../models/user.dart';
import 'accounts_screen.dart';
import 'bookings_screen.dart';
import 'profile_screen.dart';
import 'transfer_screen.dart';

class HomeShell extends StatefulWidget {
  final User? user;

  const HomeShell({super.key, this.user});

  @override
  State<HomeShell> createState() => _HomeShellState();
}

class _HomeShellState extends State<HomeShell> {
  int _index = 0;

  @override
  Widget build(BuildContext context) {
    final pages = [
      AccountsScreen(user: widget.user),
      const BookingsScreen(),
      const TransferScreen(),
      const ProfileScreen(),
    ];

    final s = S.of(context);
    return Scaffold(
      body: IndexedStack(index: _index, children: pages),
      bottomNavigationBar: NavigationBar(
        selectedIndex: _index,
        onDestinationSelected: (i) => setState(() => _index = i),
        destinations: [
          NavigationDestination(icon: const Icon(Icons.home), label: s.navStart),
          NavigationDestination(icon: const Icon(Icons.receipt_long), label: s.navBookings),
          NavigationDestination(icon: const Icon(Icons.send), label: s.navTransfer),
          NavigationDestination(icon: const Icon(Icons.person), label: s.navProfile),
        ],
      ),
    );
  }
}

// Platzhalter bis DA1 / H3 fertig sind
class ComingSoon extends StatelessWidget {
  final String title;

  const ComingSoon({super.key, required this.title});

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text(title)),
      body: const Center(child: Text('kommt bald')),
    );
  }
}
