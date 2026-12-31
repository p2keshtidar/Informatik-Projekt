import 'package:flutter/material.dart';
import '../api/api_client.dart';
import '../l10n/strings.dart';
import '../models/category.dart';
import '../widgets/category_icon.dart';

// §3.1 Kategorien: Standard- und eigene Kategorien anzeigen, eigene anlegen.
class CategoriesScreen extends StatefulWidget {
  final ApiClient? api;

  const CategoriesScreen({super.key, this.api});

  @override
  State<CategoriesScreen> createState() => _CategoriesScreenState();
}

class _CategoriesScreenState extends State<CategoriesScreen> {
  late final ApiClient _api = widget.api ?? ApiClient();
  late Future<List<Category>> _categories = _api.categories();

  Future<void> _add() async {
    final name = await addCategoryDialog(context, _api);
    if (name == null || !mounted) return;
    setState(() {
      _categories = _api.categories();
    });
  }

  @override
  Widget build(BuildContext context) {
    final s = S.of(context);
    return Scaffold(
      appBar: AppBar(title: Text(s.categories)),
      floatingActionButton: FloatingActionButton.extended(
        key: const Key('addCategory'),
        onPressed: _add,
        icon: const Icon(Icons.add),
        label: Text(s.newCategory),
      ),
      body: FutureBuilder<List<Category>>(
        future: _categories,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) {
            return const Center(child: CircularProgressIndicator());
          }
          if (snap.hasError) return Center(child: Text('${snap.error}'));
          final list = snap.data!;
          final standard = list.where((c) => !c.own).toList();
          final own = list.where((c) => c.own).toList();
          return ListView(
            padding: const EdgeInsets.fromLTRB(8, 8, 8, 88),
            children: [
              _Header(s.standardCategories),
              for (final c in standard) _CategoryTile(c),
              _Header(s.ownCategories),
              if (own.isEmpty)
                Padding(padding: const EdgeInsets.all(16), child: Text(s.noOwnCategories))
              else
                for (final c in own) _CategoryTile(c),
            ],
          );
        },
      ),
    );
  }
}

class _Header extends StatelessWidget {
  final String text;

  const _Header(this.text);

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.fromLTRB(16, 16, 16, 4),
        child: Text(text, style: Theme.of(context).textTheme.titleSmall),
      );
}

class _CategoryTile extends StatelessWidget {
  final Category category;

  const _CategoryTile(this.category);

  @override
  Widget build(BuildContext context) => ListTile(
        leading: CategoryIcon(category: category.name),
        title: Text(category.name, overflow: TextOverflow.ellipsis),
      );
}

// Dialog "Neue Kategorie": legt sie an und gibt den Namen zurück (null = abgebrochen/Fehler).
// Fehler vom Server (409 "Diese Kategorie gibt es schon", 400 zu lang) als Snackbar.
Future<String?> addCategoryDialog(BuildContext context, ApiClient api) async {
  final s = S.of(context);
  final messenger = ScaffoldMessenger.of(context);
  final name = TextEditingController();
  final ok = await showDialog<bool>(
    context: context,
    builder: (ctx) => AlertDialog(
      title: Text(s.newCategory),
      content: TextField(
        key: const Key('categoryName'),
        controller: name,
        autofocus: true,
        maxLength: 30,
        decoration: InputDecoration(labelText: s.categoryName),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.pop(ctx, false), child: Text(s.cancel)),
        FilledButton(
          key: const Key('categorySave'),
          onPressed: () => Navigator.pop(ctx, true),
          child: Text(s.add),
        ),
      ],
    ),
  );
  if (ok != true || name.text.trim().isEmpty) return null;
  try {
    final c = await api.addCategory(name.text.trim());
    messenger.showSnackBar(SnackBar(content: Text(s.categoryAdded)));
    return c.name;
  } on ApiException catch (e) {
    messenger.showSnackBar(SnackBar(content: Text(e.message)));
    return null;
  }
}

// Auswahl beim Umkategorisieren: alle Kategorien + "Neue Kategorie …".
// Gibt den gewählten Namen zurück.
Future<String?> pickCategory(BuildContext context, ApiClient api, String? current) async {
  final s = S.of(context);
  final choice = await showModalBottomSheet<String>(
    context: context,
    isScrollControlled: true,
    builder: (ctx) => SafeArea(
      child: FutureBuilder<List<Category>>(
        future: api.categories(),
        builder: (ctx, snap) {
          if (snap.connectionState != ConnectionState.done) {
            return const SizedBox(height: 160, child: Center(child: CircularProgressIndicator()));
          }
          if (snap.hasError) {
            return Padding(padding: const EdgeInsets.all(24), child: Text('${snap.error}'));
          }
          return ConstrainedBox(
            constraints: BoxConstraints(maxHeight: MediaQuery.of(ctx).size.height * 0.7),
            child: ListView(
              shrinkWrap: true,
              children: [
                ListTile(title: Text(s.chooseCategory, style: Theme.of(ctx).textTheme.titleMedium)),
                for (final c in snap.data!)
                  ListTile(
                    key: Key('pick-${c.name}'),
                    leading: CategoryIcon(category: c.name),
                    title: Text(c.name),
                    trailing: c.name == current ? const Icon(Icons.check) : null,
                    onTap: () => Navigator.pop(ctx, c.name),
                  ),
                ListTile(
                  key: const Key('pickNew'),
                  leading: const Icon(Icons.add),
                  title: Text(s.newCategory),
                  onTap: () => Navigator.pop(ctx, ''), // '' = neue anlegen
                ),
              ],
            ),
          );
        },
      ),
    ),
  );
  if (choice == null || !context.mounted) return null;
  if (choice.isEmpty) return addCategoryDialog(context, api);
  return choice;
}