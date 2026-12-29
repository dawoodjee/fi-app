import ReceiptCore
import SwiftUI
import UniformTypeIdentifiers

/// Entry point for Fi — zero-prompt receipt capture, financial insights, and team onboarding.
@main
struct FiApp: App {
    @State private var store = ReceiptStore()

    init() {
        SpaceMonoFont.registerIfNeeded()
    }

    var body: some Scene {
        WindowGroup {
            RootNavigationView(store: store)
        }
        #if os(macOS)
        .defaultSize(width: 1080, height: 740)
        #endif

        #if os(macOS)
        Settings {
            SettingsView(store: store, isStandaloneWindow: true)
                .frame(width: 560, height: 640)
        }
        #endif
    }
}

enum AppDestination: String, CaseIterable, Identifiable {
    case inbox
    case insights
    case settings

    var id: String { rawValue }

    var title: String {
        switch self {
        case .inbox: "Receipts"
        case .insights: "Insights"
        case .settings: "Account"
        }
    }

    var systemImage: String {
        switch self {
        case .inbox: "doc.text"
        case .insights: "chart.pie"
        case .settings: "person.crop.circle"
        }
    }
}

struct RootNavigationView: View {
    @Bindable var store: ReceiptStore
    @Environment(\.scenePhase) private var scenePhase
    @State private var selectedTab: AppDestination = .inbox
    @State private var selectedReceiptID: UUID?
    @State private var showScanner = false
    @State private var showFileImporter = false
    @State private var showFirstScanModelOffer = false
    @State private var postScanResult: QuickCaptureResult?
    @State private var pendingDuplicateResult: QuickCaptureResult?
    @State private var multiPageDraft: [Data]?
    @State private var lowQualityBanner: String?
    @State private var columnVisibility: NavigationSplitViewVisibility = .all

    #if os(iOS)
    @Environment(\.horizontalSizeClass) private var sizeClass
    #endif

    private var useSplitView: Bool {
        #if os(macOS)
        return true
        #elseif os(iOS)
        return sizeClass == .regular
        #else
        return false
        #endif
    }

    private var showToolbarLogo: Bool {
        !useSplitView || columnVisibility == .detailOnly
    }

    var body: some View {
        Group {
            if useSplitView {
                splitLayout
            } else {
                compactLayout
            }
        }
        .sheet(isPresented: $showScanner) {
            DocumentScannerView(
                onScan: { pages in
                    showScanner = false
                    handleScannedPages(pages)
                },
                onCancel: { showScanner = false }
            )
        }
        .sheet(item: Binding(
            get: { multiPageDraft.map { MultiPageWrapper(pages: $0) } },
            set: { if $0 == nil { multiPageDraft = nil } }
        )) { wrapper in
            MultiPageReviewSheet(
                pages: wrapper.pages,
                onAddPage: {
                    multiPageDraft = nil
                    triggerScan()
                },
                onStitch: { ordered in
                    multiPageDraft = nil
                    Task {
                        if let stitched = ImagePrepPipeline.stitchPagesVertically(ordered) {
                            await ingestSinglePage(stitched)
                        }
                    }
                },
                onSaveSeparately: { ordered in
                    multiPageDraft = nil
                    Task {
                        for page in ordered {
                            await ingestSinglePage(page)
                        }
                    }
                },
                onCancel: { multiPageDraft = nil }
            )
        }
        .alert(
            "Possible Duplicate",
            isPresented: Binding(
                get: { pendingDuplicateResult != nil },
                set: { if !$0 { pendingDuplicateResult = nil } }
            ),
            presenting: pendingDuplicateResult
        ) { dupResult in
            Button("Keep Anyway") {
                store.commitPendingCapture(dupResult)
                selectedReceiptID = dupResult.record.id
                pendingDuplicateResult = nil
            }
            Button("Discard", role: .destructive) {
                pendingDuplicateResult = nil
            }
        } message: { dupResult in
            if let dup = dupResult.duplicateMatch {
                Text("\(dup.reason): matches \(dup.merchant)\(dup.total.map { " (\(ReceiptFormat.money($0, currency: dupResult.record.currency)))" } ?? "").")
            } else {
                Text("This photo looks like an existing receipt.")
            }
        }
        .sheet(item: Binding(
            get: { postScanResult.map { PostScanWrapper(result: $0) } },
            set: { if $0 == nil { postScanResult = nil } }
        )) { wrapper in
            PostScanPreviewSheet(
                store: store,
                result: wrapper.result,
                onScanNext: {
                    postScanResult = nil
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.18) {
                        triggerScan()
                    }
                },
                onDone: {
                    postScanResult = nil
                    if !store.receipts.isEmpty && !store.hasOfferedLocalModelDownload && !OnDeviceModelManager.hasAnyInstalledModel() {
                        store.hasOfferedLocalModelDownload = true
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) {
                            showFirstScanModelOffer = true
                        }
                    }
                }
            )
        }
        .alert("Download offline AI model?", isPresented: $showFirstScanModelOffer) {
            Button("Download SmolLM2 (270 MB)") {
                if let spec = OnDeviceModelSpec.catalog.first {
                    store.localAIConfig.enabled = true
                    store.localAIConfig.selectedLocalModelId = spec.id
                    Task {
                        _ = try? await OnDeviceModelManager.download(spec) { _ in }
                    }
                }
            }
            Button("Choose in Settings") {
                store.localAIConfig.enabled = true
                selectedTab = .settings
            }
            Button("Not now", role: .cancel) {}
        } message: {
            Text("Improve receipt reading offline with a tiny on-device model. Downloads pause and resume automatically.")
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active {
                Task { await store.autoRefreshIfNeeded() }
            }
        }
        .task {
            while !Task.isCancelled {
                try? await Task.sleep(for: .seconds(60))
                if scenePhase == .active {
                    await store.autoRefreshIfNeeded()
                }
            }
        }
        .fileImporter(
            isPresented: $showFileImporter,
            allowedContentTypes: [.image],
            allowsMultipleSelection: true
        ) { result in
            if case .success(let urls) = result {
                var pages: [Data] = []
                for url in urls {
                    let accessed = url.startAccessingSecurityScopedResource()
                    defer { if accessed { url.stopAccessingSecurityScopedResource() } }
                    if let data = try? Data(contentsOf: url) {
                        pages.append(data)
                    }
                }
                if !pages.isEmpty {
                    handleScannedPages(pages)
                }
            }
        }
        #if DEBUG
        .onAppear {
            let args = ProcessInfo.processInfo.arguments
            if let idx = args.firstIndex(of: "--screen"), args.indices.contains(idx + 1),
               let dest = AppDestination(rawValue: args[idx + 1]) {
                selectedTab = dest
            }
        }
        #endif
    }

    private func triggerScan() {
        lowQualityBanner = nil
        #if canImport(UIKit) && canImport(VisionKit) && !targetEnvironment(simulator)
        showScanner = true
        #else
        showFileImporter = true
        #endif
    }

    private func handleScannedPages(_ pages: [Data]) {
        guard !pages.isEmpty else { return }
        if pages.count > 1 {
            multiPageDraft = pages
            return
        }
        Task {
            await ingestSinglePage(pages[0])
        }
    }

    private func ingestSinglePage(_ raw: Data) async {
        guard let final = await store.ingestQuickCapture(rawData: raw) else { return }
        if final.duplicateMatch != nil {
            pendingDuplicateResult = final
            return
        }
        selectedReceiptID = final.record.id

        // Quality-gated routing (A on good quality + preview mode; B on poor quality or batch mode).
        if store.postScanMode == .preview && final.isGoodQuality {
            lowQualityBanner = nil
            postScanResult = final
        } else if !final.isGoodQuality {
            lowQualityBanner = "Saved — image looked unclear. Try steadier light for sharper totals."
            #if canImport(UIKit) && canImport(VisionKit) && !targetEnvironment(simulator)
            showScanner = true
            #else
            postScanResult = final
            #endif
        } else {
            // Continuous / Batch mode: keep user ready to scan the next receipt immediately.
            #if canImport(UIKit) && canImport(VisionKit) && !targetEnvironment(simulator)
            showScanner = true
            #endif
        }
    }

    private var compactLayout: some View {
        TabView(selection: $selectedTab) {
            NavigationStack {
                InboxView(
                    store: store,
                    selectedReceiptID: $selectedReceiptID,
                    onScanTap: triggerScan,
                    onImportTap: { showFileImporter = true },
                    lowQualityBanner: $lowQualityBanner,
                    showLeadingLogo: true
                )
            }
            .tabItem {
                Label("Receipts", systemImage: "doc.text")
            }
            .tag(AppDestination.inbox)

            NavigationStack {
                InsightsView(store: store, showLeadingLogo: true)
            }
            .tabItem {
                Label("Insights", systemImage: "chart.pie")
            }
            .tag(AppDestination.insights)

            NavigationStack {
                SettingsView(store: store, showLeadingLogo: true)
            }
            .tabItem {
                Label("Account", systemImage: "person.crop.circle")
            }
            .tag(AppDestination.settings)
        }
        .tint(.primary)
    }

    private var splitSelection: Binding<AppDestination?> {
        Binding(
            get: { selectedTab },
            set: { newValue in
                if let newValue { selectedTab = newValue }
            }
        )
    }

    private var splitLayout: some View {
        NavigationSplitView(columnVisibility: $columnVisibility) {
            List(selection: splitSelection) {
                Section {
                    Menu {
                        ForEach(store.savedSessions) { account in
                            Button {
                                store.switchAccount(to: account.accountID)
                            } label: {
                                HStack {
                                    Text("\(account.displayCompanyName) · \(account.fullName)")
                                    if account.accountID == store.activeAccountID {
                                        Image(systemName: "checkmark")
                                    }
                                }
                            }
                        }
                        Divider()
                        Button {
                            selectedTab = .settings
                        } label: {
                            Label("Manage Accounts", systemImage: "person.2")
                        }
                    } label: {
                        HStack(spacing: 10) {
                            FiLogoBadge(size: 32)
                            VStack(alignment: .leading, spacing: 1) {
                                Text(store.activeCompanyName)
                                    .font(SpaceMonoFont.regular(size: 15))
                                    .foregroundStyle(.primary)
                                    .lineLimit(1)
                                Text(store.isSignedIn ? (store.frappeSession?.roleLabel ?? "Connected") : "Sign in")
                                    .font(.caption2)
                                    .foregroundStyle(store.isSignedIn ? .green : .secondary)
                                    .lineLimit(1)
                            }
                            Spacer()
                            if store.savedSessions.count > 1 {
                                Image(systemName: "chevron.up.chevron.down")
                                    .font(.caption2)
                                    .foregroundStyle(.secondary)
                            }
                        }
                        .padding(.vertical, 4)
                    }
                    .buttonStyle(.plain)
                }

                Section {
                    ForEach(AppDestination.allCases) { item in
                        Label(item.title, systemImage: item.systemImage)
                            .tag(item)
                    }
                }

                Section {
                    Button(action: triggerScan) {
                        Label("Scan", systemImage: "camera.viewfinder")
                            .fontWeight(.semibold)
                    }
                    .keyboardShortcut("n", modifiers: [.command])
                }
            }
            .navigationSplitViewColumnWidth(min: 210, ideal: 240)
        } detail: {
            switch selectedTab {
            case .inbox:
                NavigationStack {
                    InboxView(
                        store: store,
                        selectedReceiptID: $selectedReceiptID,
                        onScanTap: triggerScan,
                        onImportTap: { showFileImporter = true },
                        lowQualityBanner: $lowQualityBanner,
                        showLeadingLogo: showToolbarLogo
                    )
                }
            case .insights:
                NavigationStack {
                    InsightsView(store: store, showLeadingLogo: showToolbarLogo)
                }
            case .settings:
                NavigationStack {
                    SettingsView(store: store, showLeadingLogo: showToolbarLogo)
                }
            }
        }
        .tint(.primary)
    }
}

private struct MultiPageWrapper: Identifiable {
    let id = UUID()
    let pages: [Data]
}

private struct PostScanWrapper: Identifiable {
    let result: QuickCaptureResult
    var id: UUID { result.record.id }
}

#Preview("Fi App") {
    RootNavigationView(store: ReceiptStore())
}
