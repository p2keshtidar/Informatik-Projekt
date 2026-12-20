import 'package:flutter/material.dart';

import '../theme/app_theme.dart';

// Farbiger Kreis mit Icon je Kategorie (Lebensmittel grün, Shopping pink, Abos lila …)
class CategoryIcon extends StatelessWidget {
  final String? category;

  const CategoryIcon({super.key, required this.category});

  @override
  Widget build(BuildContext context) {
    final color = AppColors.categoryColor(category);
    return CircleAvatar(
      backgroundColor: color.withValues(alpha: 0.18),
      foregroundColor: color,
      child: Icon(AppColors.categoryIcon(category), size: 22),
    );
  }
}
