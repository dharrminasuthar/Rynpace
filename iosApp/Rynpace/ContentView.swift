import SwiftUI
import RynpaceShared

private extension Color {
    init(hex: Int64) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(red: r, green: g, blue: b)
    }
}

private enum RynpacePalette {
    static let canvas = Color(hex: RynpaceBrandTokens.shared.DARK_CANVAS_HEX)
    static let surface = Color(hex: RynpaceBrandTokens.shared.DARK_SURFACE_HEX)
    static let border = Color(hex: RynpaceBrandTokens.shared.DARK_BORDER_HEX)
    static let plasma = Color(hex: RynpaceBrandTokens.shared.PLASMA_MAGENTA_HEX)
    static let crimson = Color(hex: RynpaceBrandTokens.shared.PLASMA_CRIMSON_HEX)
    static let emerald = Color(hex: RynpaceBrandTokens.shared.PROTEIN_EMERALD_HEX)
    static let amber = Color(hex: RynpaceBrandTokens.shared.CARBS_AMBER_HEX)
    static let sky = Color(hex: RynpaceBrandTokens.shared.HYDRATION_SKY_HEX)
}

struct ContentView: View {
    var body: some View {
        TabView {
            TodaySharedView()
                .tabItem {
                    Label("Today", systemImage: "circle.circle.fill")
                }

            TrainSharedView()
                .tabItem {
                    Label("Train", systemImage: "dumbbell.fill")
                }

            FuelSharedView()
                .tabItem {
                    Label("Fuel", systemImage: "fork.knife")
                }
        }
        .tint(RynpacePalette.plasma)
    }
}

private struct TodaySharedView: View {
    @State private var baseKcal: Double = 2200
    @State private var steps: Double = 8200
    @State private var consumedKcal: Double = 1640

    private var summary: DailyEnergySnapshot {
        RynpaceSharedApi.shared.dailyEnergySummary(
            baseKcal: Int32(baseKcal),
            strengthMinutes: 45,
            strengthVolumeKg: 8250.0,
            cardioKcal: 160,
            steps: Int32(steps),
            consumedKcal: Int32(consumedKcal)
        )
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    Text(RynpaceSharedApi.shared.platformSummary())
                        .font(.caption.monospaced())
                        .foregroundStyle(RynpacePalette.plasma)

                    VStack(alignment: .leading, spacing: 12) {
                        HStack {
                            VStack(alignment: .leading, spacing: 4) {
                                Text("DAILY ENERGY BUDGET")
                                    .font(.caption2.bold())
                                    .foregroundStyle(.secondary)
                                Text("\(summary.remainingKcal) kcal left")
                                    .font(.title.bold())
                                    .foregroundStyle(.white)
                            }
                            Spacer()
                            Text("\(summary.percentComplete)%")
                                .font(.title2.bold().monospacedDigit())
                                .foregroundStyle(RynpacePalette.plasma)
                        }

                        ProgressView(value: summary.progressFraction)
                            .tint(RynpacePalette.plasma)

                        HStack(spacing: 12) {
                            MetricPill(title: "Target", value: "\(summary.targetKcal)", color: RynpacePalette.emerald)
                            MetricPill(title: "Activity", value: "+\(summary.activityKcal)", color: RynpacePalette.amber)
                            MetricPill(title: "Steps", value: "\(Int(steps))", color: RynpacePalette.sky)
                        }
                    }
                    .padding(18)
                    .background(RynpacePalette.surface)
                    .overlay(RoundedRectangle(cornerRadius: 18).stroke(RynpacePalette.border, lineWidth: 1))
                    .clipShape(RoundedRectangle(cornerRadius: 18))

                    VStack(alignment: .leading, spacing: 14) {
                        Text("Adjust Sample Day (Shared Kotlin Engine)")
                            .font(.subheadline.bold())
                            .foregroundStyle(.white)

                        LabeledSlider(label: "Steps", value: $steps, range: 0...20000, step: 500)
                        LabeledSlider(label: "Consumed kcal", value: $consumedKcal, range: 0...3500, step: 50)
                        LabeledSlider(label: "Base Target kcal", value: $baseKcal, range: 1400...3400, step: 50)
                    }
                    .padding(18)
                    .background(RynpacePalette.surface)
                    .overlay(RoundedRectangle(cornerRadius: 18).stroke(RynpacePalette.border, lineWidth: 1))
                    .clipShape(RoundedRectangle(cornerRadius: 18))
                }
                .padding(18)
            }
            .background(RynpacePalette.canvas.ignoresSafeArea())
            .navigationTitle("Today")
        }
    }
}

private struct TrainSharedView: View {
    @State private var weightKg: Double = 100.0
    @State private var reps: Double = 5.0
    @State private var usePounds: Bool = false

    private var oneRm: Ensemble1RmResult {
        RynpaceSharedApi.shared.estimateOneRepMax(weightKg: weightKg, reps: Int32(reps))
    }

    private var plates: BarbellPlateBreakdown {
        RynpaceSharedApi.shared.calculateBarbellPlates(
            targetWeightKg: weightKg,
            barWeightKg: 20.0,
            usePounds: usePounds
        )
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    VStack(alignment: .leading, spacing: 12) {
                        Text("ENSEMBLE 1RM & BARBELL LOADER")
                            .font(.caption2.bold())
                            .foregroundStyle(RynpacePalette.plasma)
                        Text(String(format: "%.1f kg Est. 1RM", oneRm.estimated1RmKg))
                            .font(.largeTitle.bold().monospacedDigit())
                            .foregroundStyle(.white)
                        Text(String(format: "Range %.1f – %.1f kg", oneRm.lowKg, oneRm.highKg))
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                        Divider().overlay(RynpacePalette.border)
                        HStack {
                            Text("Load per side")
                                .foregroundStyle(.secondary)
                            Spacer()
                            Text(plates.formatPerSide())
                                .font(.headline.monospaced())
                                .foregroundStyle(RynpacePalette.emerald)
                        }
                    }
                    .padding(18)
                    .background(RynpacePalette.surface)
                    .overlay(RoundedRectangle(cornerRadius: 18).stroke(RynpacePalette.border, lineWidth: 1))
                    .clipShape(RoundedRectangle(cornerRadius: 18))

                    VStack(alignment: .leading, spacing: 14) {
                        LabeledSlider(label: "Working Weight (kg)", value: $weightKg, range: 20...220, step: 2.5)
                        LabeledSlider(label: "Reps", value: $reps, range: 1...15, step: 1)
                        Toggle("Show Plate Breakdown in lb", isOn: $usePounds)
                            .tint(RynpacePalette.plasma)
                            .foregroundStyle(.white)
                    }
                    .padding(18)
                    .background(RynpacePalette.surface)
                    .overlay(RoundedRectangle(cornerRadius: 18).stroke(RynpacePalette.border, lineWidth: 1))
                    .clipShape(RoundedRectangle(cornerRadius: 18))
                }
                .padding(18)
            }
            .background(RynpacePalette.canvas.ignoresSafeArea())
            .navigationTitle("Train")
        }
    }
}

private struct FuelSharedView: View {
    @State private var mealInput: String = "2 eggs, a banana and 200g greek yogurt"

    private var parsedItems: [ParsedMealItem] {
        RynpaceSharedApi.shared.parseOfflineMeal(description: mealInput)
    }

    private var totalCalories: Int {
        Int(parsedItems.reduce(0.0) { $0 + $1.calories }.rounded())
    }

    private var totalProtein: Int {
        Int(parsedItems.reduce(0.0) { $0 + $1.proteinG }.rounded())
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    VStack(alignment: .leading, spacing: 10) {
                        Text("OFFLINE MEAL PARSER (\(RynpaceSharedApi.shared.offlineFoodCount()) WHOLE FOODS)")
                            .font(.caption2.bold())
                            .foregroundStyle(RynpacePalette.plasma)
                        TextField("Describe your meal offline...", text: $mealInput, axis: .vertical)
                            .lineLimit(2...4)
                            .padding(12)
                            .background(RynpacePalette.canvas)
                            .overlay(RoundedRectangle(cornerRadius: 12).stroke(RynpacePalette.border, lineWidth: 1))
                            .clipShape(RoundedRectangle(cornerRadius: 12))
                            .foregroundStyle(.white)

                        HStack(spacing: 12) {
                            MetricPill(title: "Calories", value: "\(totalCalories) kcal", color: RynpacePalette.plasma)
                            MetricPill(title: "Protein", value: "\(totalProtein) g", color: RynpacePalette.emerald)
                        }
                    }
                    .padding(18)
                    .background(RynpacePalette.surface)
                    .overlay(RoundedRectangle(cornerRadius: 18).stroke(RynpacePalette.border, lineWidth: 1))
                    .clipShape(RoundedRectangle(cornerRadius: 18))

                    ForEach(Array(parsedItems.enumerated()), id: \.offset) { _, item in
                        HStack {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(item.matchedFood.name)
                                    .font(.headline)
                                    .foregroundStyle(.white)
                                Text(item.quantityLabel)
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                            Spacer()
                            VStack(alignment: .trailing, spacing: 4) {
                                Text("\(Int(item.calories.rounded())) kcal")
                                    .font(.subheadline.bold().monospacedDigit())
                                    .foregroundStyle(RynpacePalette.plasma)
                                Text(String(format: "P %.0fg · C %.0fg · F %.0fg", item.proteinG, item.carbsG, item.fatG))
                                    .font(.caption.monospacedDigit())
                                    .foregroundStyle(.secondary)
                            }
                        }
                        .padding(14)
                        .background(RynpacePalette.surface)
                        .overlay(RoundedRectangle(cornerRadius: 14).stroke(RynpacePalette.border, lineWidth: 1))
                        .clipShape(RoundedRectangle(cornerRadius: 14))
                    }
                }
                .padding(18)
            }
            .background(RynpacePalette.canvas.ignoresSafeArea())
            .navigationTitle("Fuel")
        }
    }
}

private struct MetricPill: View {
    let title: String
    let value: String
    let color: Color

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title.uppercased())
                .font(.caption2.bold())
                .foregroundStyle(.secondary)
            Text(value)
                .font(.headline.monospacedDigit())
                .foregroundStyle(color)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12)
        .background(RynpacePalette.canvas)
        .overlay(RoundedRectangle(cornerRadius: 12).stroke(RynpacePalette.border, lineWidth: 1))
        .clipShape(RoundedRectangle(cornerRadius: 12))
    }
}

private struct LabeledSlider: View {
    let label: String
    @Binding var value: Double
    let range: ClosedRange<Double>
    let step: Double

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text(label)
                    .font(.caption)
                    .foregroundStyle(.secondary)
                Spacer()
                Text(step < 1 ? String(format: "%.1f", value) : "\(Int(value))")
                    .font(.caption.bold().monospacedDigit())
                    .foregroundStyle(.white)
            }
            Slider(value: $value, in: range, step: step)
                .tint(RynpacePalette.plasma)
        }
    }
}
