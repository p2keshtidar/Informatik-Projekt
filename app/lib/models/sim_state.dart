// §8 Simulationszeit (AD1) – GET/POST /api/admin/sim (nur Rolle ADMIN)
class SimState {
  final DateTime date; // heutiges Simulationsdatum, z. B. 2027-01-04
  final int offsetDays; // so viele Tage ist die Uhr schon vorgespult
  final List<String> jobsRun; // nach dem Vorspulen: SALARY, SAVINGS_RATE, …

  const SimState({required this.date, required this.offsetDays, this.jobsRun = const []});

  factory SimState.fromJson(Map<String, dynamic> json) => SimState(
        date: DateTime.parse(json['date'] as String),
        offsetDays: json['offsetDays'] as int,
        jobsRun: ((json['jobsRun'] as List?) ?? []).map((e) => e as String).toList(),
      );
}