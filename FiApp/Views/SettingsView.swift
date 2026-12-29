import ReceiptCore
import SwiftUI

#if canImport(UIKit)
import UIKit
#elseif canImport(AppKit)
import AppKit
#endif

/// Account, Multi-Site Switcher, QR Team Onboarding, and Role-Gated Admin/Technical Settings.
struct SettingsView: View {
    @Bindable var store: ReceiptStore
    var isStandaloneWindow: Bool = false
    var showLeadingLogo: Bool = false

    @State private var showAddAccountForm = false
    @State private var showQRScanner = false
    @State private var showInviteSheet = false
    @State private var showSelfLinkSheet = false

    @State private var siteURLInput = "https://fi.bantoo.app"
    @State private var useSelfHosted = false
    @State private var username = ""
    @State private var password = ""
    @State private var isAuthenticating = false
    @State private var isPulling = false
    @State private var authMessage: String?

    // Admin workspace config state
    @State private var adminCompanyName = ""
    @State private var adminCurrency = "ZMW"
    @State private var adminTeamVisibility = "own_only"
    @State private var adminAIMode = "shared_mcp"
    @State private var adminAIProvider = "gemini"
    @State private var adminAIModel = "gemini-2.5-flash"
    @State private var adminAIKey = ""
    @State private var adminERPNextURL = ""
    @State private var adminERPNextCompany = ""
    @State private var adminERPNextKey = ""
    @State private var adminERPNextSecret = ""
    @State private var isTestingERPNext = false
    @State private var isSavingConfig = false
    @State private var configMessage: String?
    @State private var newCategoryName = ""
    @State private var showUnlockPilotConfirm = false

    @State private var mcpStatusMessage: String?
    @State private var copiedMCPConfig = false
    @State private var isTestingLocalAI = false
    @State private var localAIMessage: String?
    @State private var showWhatsNew = false
    @State private var showMergeVendors = false
    @State private var mergeTargetName = ""
    @State private var mergeSelected: Set<String> = []
    @State private var downloadingModelID: String?
    @State private var modelDownloadProgress: Double = 0
    @State private var modelDownloadStatus: String?
    @State private var modelDownloadTask: Task<Void, Never>?
    @State private var modelTick = 0

    private static let mcpBinaryPath = "/Users/quan/Swift/MCP/fi-mcp"

    var body: some View {
        Group {
            #if os(macOS)
            if isStandaloneWindow {
                accountForm
            } else {
                ScrollView {
                    accountForm
                        .frame(maxWidth: 680)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                }
            }
            #else
            accountForm
            #endif
        }
        .navigationTitle("Account")
        .toolbar {
            if showLeadingLogo {
                #if os(macOS)
                ToolbarItem(placement: .navigation) {
                    FiLogoBadge(size: 26)
                }
                #else
                ToolbarItem(placement: .topBarLeading) {
                    FiLogoBadge(size: 28)
                }
                #endif
            }
        }
        .sheet(isPresented: $showQRScanner) {
            QRLinkScannerSheet(fallbackSiteURL: siteURLInput) { payload in
                try await store.signInWithQR(payload, fallbackSiteURL: siteURLInput)
                authMessage = "Connected to \(store.activeCompanyName)."
                loadAdminFields()
            }
            #if os(macOS)
            .frame(minWidth: 420, minHeight: 380)
            #endif
        }
        .sheet(isPresented: $showInviteSheet) {
            TeamInviteQRSheet(store: store, selfLinkOnly: false)
                #if os(macOS)
                .frame(minWidth: 440, minHeight: 460)
                #endif
        }
        .sheet(isPresented: $showSelfLinkSheet) {
            TeamInviteQRSheet(store: store, selfLinkOnly: true)
                #if os(macOS)
                .frame(minWidth: 400, minHeight: 420)
                #endif
        }
        .sheet(isPresented: $showWhatsNew) {
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 10) {
                    FiLogoBadge(size: 30)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("What's New")
                            .font(.headline)
                        Text(FiAppInfo.version)
                            .font(SpaceMonoFont.regular(size: 11))
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                    Button("Done") { showWhatsNew = false }
                        .buttonStyle(.plain)
                        .font(.subheadline.weight(.medium))
                }
                Divider()
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        ForEach(FiAppInfo.whatsNew) { entry in
                            VStack(alignment: .leading, spacing: 4) {
                                HStack(spacing: 8) {
                                    Text(entry.version)
                                        .font(SpaceMonoFont.regular(size: 11))
                                    Text(entry.title)
                                        .font(.caption.weight(.medium))
                                        .foregroundStyle(.secondary)
                                }
                                ForEach(entry.items, id: \.self) { line in
                                    Text("•  \(line)")
                                        .font(.caption)
                                        .foregroundStyle(.primary)
                                }
                            }
                        }
                    }
                }
            }
            .padding(22)
            .presentationDetents([.medium])
            #if os(macOS)
            .frame(minWidth: 380, minHeight: 360)
            #endif
        }
        .sheet(isPresented: $showMergeVendors) {
            NavigationStack {
                Form {
                    Section("Pick spellings to combine") {
                        ForEach(store.knownMerchants, id: \.self) { m in
                            let isSel = mergeSelected.contains(m)
                            Button {
                                if isSel { mergeSelected.remove(m) }
                                else {
                                    mergeSelected.insert(m)
                                    if mergeTargetName.isEmpty { mergeTargetName = m }
                                }
                            } label: {
                                HStack {
                                    Text(m).foregroundStyle(.primary)
                                    Spacer()
                                    if isSel { Image(systemName: "checkmark.circle.fill").foregroundStyle(.green) }
                                }
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    Section("Target merchant name") {
                        TextField("Canonical name", text: $mergeTargetName)
                    }
                }
                .navigationTitle("Merge Vendors")
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("Cancel") { showMergeVendors = false } }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Merge") {
                            let srcs = Array(mergeSelected)
                            let tgt = mergeTargetName
                            Task {
                                let count = await store.mergeVendors(sources: srcs, target: tgt)
                                authMessage = "Merged \(count) receipt(s) into \(tgt)."
                                showMergeVendors = false
                            }
                        }
                        .disabled(mergeSelected.isEmpty || mergeTargetName.trimmingCharacters(in: .whitespaces).isEmpty)
                    }
                }
            }
            #if os(macOS)
            .frame(minWidth: 380, minHeight: 400)
            #endif
        }
        .onAppear {
            loadAdminFields()
        }
        .onChange(of: store.activeAccountID) { _, _ in
            loadAdminFields()
        }
    }

    private var accountForm: some View {
        Form {
            if store.needsCompanySetup {
                FirstAdminCompanySetupCard(store: store)
            }

            accountsSection
            scanDefaultsSection
            localAISection
            categoriesSection

            // Admin & Technical settings strictly visible to System Manager
            if store.isSystemManager {
                teamAndAISection
                technicalToggleSection
                if store.showTechnicalDetails {
                    technicalDetailsSection
                }
            }

            aboutSection
        }
        .formStyle(.grouped)
    }

    // MARK: - About & Credits

    private var aboutSection: some View {
        Section {
            HStack(spacing: 12) {
                FiLogoBadge(size: 34)
                VStack(alignment: .leading, spacing: 2) {
                    Text("Fi")
                        .font(.subheadline.weight(.semibold))
                    Button {
                        showWhatsNew = true
                    } label: {
                        Text("Version \(FiAppInfo.version)  ·  What's new")
                            .font(SpaceMonoFont.regular(size: 11))
                            .foregroundStyle(.secondary)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(Color.secondary.opacity(0.10), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    Text("Free & open source · Bring your own AI")
                        .font(.caption2)
                        .foregroundStyle(.tertiary)
                }
                Spacer()
            }
            .padding(.vertical, 2)

            Link(destination: FiAppInfo.authorURL) {
                HStack {
                    Label("Made by \(FiAppInfo.authorName)", systemImage: "globe")
                        .foregroundStyle(.primary)
                    Spacer()
                    Text(FiAppInfo.authorDomain)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }

            Link(destination: FiAppInfo.githubURL) {
                HStack {
                    Label("GitHub", systemImage: "chevron.left.forwardslash.chevron.right")
                        .foregroundStyle(.primary)
                    Spacer()
                    Text("dawoodjee/fi-app")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }
        } header: {
            Text("About")
        }
    }

    // MARK: - Accounts & Multi-Site Switcher

    @ViewBuilder
    private var accountsSection: some View {
        Section {
            if store.savedSessions.isEmpty {
                VStack(alignment: .leading, spacing: 12) {
                    HStack(spacing: 12) {
                        FiLogoBadge(size: 40)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Connect your team")
                                .font(.headline)
                            Text("Scan an invite QR code or sign in with email.")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }

                    Button {
                        showQRScanner = true
                    } label: {
                        Label("Scan QR to Sign In", systemImage: "qrcode.viewfinder")
                            .fontWeight(.semibold)
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(.primary)
                }
                .padding(.vertical, 4)

                signInFields
            } else {
                ForEach(store.savedSessions) { account in
                    let isActive = account.accountID == store.activeAccountID
                    Button {
                        store.switchAccount(to: account.accountID)
                    } label: {
                        HStack(spacing: 12) {
                            FiLogoBadge(size: 36)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(account.displayCompanyName)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(.primary)
                                Text("\(account.fullName) · \(account.roleLabel)")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                            Spacer()
                            if isActive {
                                Image(systemName: "checkmark.circle.fill")
                                    .foregroundStyle(.green)
                            }
                        }
                    }
                    .buttonStyle(.plain)
                    .swipeActions(edge: .trailing) {
                        Button("Remove", role: .destructive) {
                            store.removeAccount(accountID: account.accountID)
                        }
                    }
                }

                // Quick actions for active account
                if store.isSystemManager {
                    Button {
                        showInviteSheet = true
                    } label: {
                        Label("Invite Team Member (QR)", systemImage: "person.badge.plus")
                    }
                } else {
                    Button {
                        showSelfLinkSheet = true
                    } label: {
                        Label("Link Another Device (QR)", systemImage: "qrcode")
                    }
                }

                HStack {
                    Button {
                        isPulling = true
                        Task {
                            await store.refreshProfile()
                            try? await store.pullFromFrappe()
                            isPulling = false
                            authMessage = "Updated."
                        }
                    } label: {
                        Label(isPulling ? "Refreshing…" : "Refresh", systemImage: "arrow.triangle.2.circlepath")
                    }
                    .disabled(isPulling)

                    Spacer()

                    Button("Sign Out", role: .destructive) {
                        store.signOut()
                        authMessage = nil
                    }
                }

                // Add another site / account
                DisclosureGroup("Add another account", isExpanded: $showAddAccountForm) {
                    Button {
                        showQRScanner = true
                    } label: {
                        Label("Scan QR Code", systemImage: "qrcode.viewfinder")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.bordered)
                    .padding(.vertical, 4)

                    signInFields
                }
            }

            if let authMessage {
                Text(authMessage)
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        } header: {
            Text("Account")
        }
    }

    @ViewBuilder
    private var signInFields: some View {
        TextField("Email", text: $username, prompt: Text("you@company.com"))
            #if os(iOS)
            .textInputAutocapitalization(.never)
            .keyboardType(.emailAddress)
            #endif
            .autocorrectionDisabled()

        SecureField("Password", text: $password)
            .onSubmit { performSignIn() }

        Toggle(isOn: $useSelfHosted) {
            VStack(alignment: .leading, spacing: 1) {
                Text("Use self-hosted server")
                    .font(.caption.weight(.medium))
                if !useSelfHosted {
                    Text("Default: fi.bantoo.app")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }
            }
        }
        .onChange(of: useSelfHosted) { _, isCustom in
            if !isCustom {
                siteURLInput = "https://fi.bantoo.app"
            }
        }

        if useSelfHosted {
            HStack {
                TextField("Self-hosted address", text: $siteURLInput, prompt: Text("https://fi.yourdomain.com"))
                    #if os(iOS)
                    .textInputAutocapitalization(.never)
                    .keyboardType(.URL)
                    #endif
                    .autocorrectionDisabled()
                    .font(.caption)
                Button("Reset") {
                    siteURLInput = "https://fi.bantoo.app"
                    useSelfHosted = false
                }
                .font(.caption2)
            }
        }

        Button {
            performSignIn()
        } label: {
            HStack {
                Spacer()
                if isAuthenticating { ProgressView().controlSize(.small) }
                Text("Sign In")
                    .fontWeight(.semibold)
                Spacer()
            }
        }
        .disabled(isAuthenticating || username.trimmingCharacters(in: .whitespaces).isEmpty || password.isEmpty)
    }

    // MARK: - Scan Defaults

    private var scanDefaultsSection: some View {
        Section {
            Picker(selection: $store.lastUsedScope) {
                Label("Business", systemImage: "briefcase").tag(ExpenseScope.business)
                Label("Personal", systemImage: "person").tag(ExpenseScope.personal)
            } label: {
                Label("Default scope", systemImage: "tag")
            }

            HStack(spacing: 6) {
                Label("After scanning", systemImage: "rectangle.stack")
                FiInfoTip(text: "Preview opens each good scan. Unclear shots prompt a retake.")
                Spacer()
                Picker("After scanning", selection: $store.postScanMode) {
                    Text("Preview").tag(PostScanBehavior.preview)
                    Text("Batch").tag(PostScanBehavior.continuous)
                }
                .pickerStyle(.segmented)
                .frame(maxWidth: 180)
            }
        } header: {
            Text("Scanning")
        }
    }

    // MARK: - Local AI (Offline)

    private var localAISection: some View {
        Section {
            Toggle(isOn: $store.localAIConfig.enabled) {
                HStack(spacing: 6) {
                    Text("Local AI (Offline)")
                        .font(.subheadline.weight(.medium))
                    FiInfoTip(text: "Runs over OCR text via Ollama or llama.cpp. Zero cloud.")
                }
            }

            if store.localAIConfig.enabled {
                HStack(spacing: 6) {
                    Text("On-Device Models (GGUF)")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.secondary)
                    FiInfoTip(text: "Cached locally. Downloads resume if interrupted.")
                }

                ForEach(OnDeviceModelSpec.catalog) { spec in
                    let installed = modelTick >= 0 && OnDeviceModelManager.isInstalled(spec)
                    let isDownloading = downloadingModelID == spec.id
                    let savedBytes = modelTick >= 0 ? OnDeviceModelManager.partialBytes(for: spec) : 0
                    HStack(alignment: .center, spacing: 10) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("\(spec.name) · \(spec.sizeMB) MB")
                                .font(.caption.weight(.medium))
                            if isDownloading {
                                ProgressView(value: modelDownloadProgress)
                                Text(modelDownloadStatus ?? "\(Int(modelDownloadProgress * 100))% downloaded")
                                    .font(.caption2)
                                    .foregroundStyle(.secondary)
                            } else if !installed && savedBytes > 0 {
                                Text("Paused · \(savedBytes / (1024 * 1024)) / \(spec.sizeMB) MB")
                                    .font(.caption2)
                                    .foregroundStyle(.orange)
                            } else {
                                Text(spec.note)
                                    .font(.caption2)
                                    .foregroundStyle(.secondary)
                            }
                        }
                        Spacer()
                        if installed {
                            Button("Delete", role: .destructive) {
                                OnDeviceModelManager.delete(spec)
                                modelTick += 1
                            }
                            .font(.caption)
                        } else if isDownloading {
                            HStack(spacing: 6) {
                                Button("Pause") {
                                    modelDownloadTask?.cancel()
                                    modelDownloadTask = nil
                                    downloadingModelID = nil
                                    modelDownloadStatus = nil
                                    modelTick += 1
                                }
                                .buttonStyle(.bordered)
                                .controlSize(.small)
                                Button("Cancel", role: .destructive) {
                                    modelDownloadTask?.cancel()
                                    modelDownloadTask = nil
                                    OnDeviceModelManager.cancelAndClear(spec)
                                    downloadingModelID = nil
                                    modelDownloadStatus = nil
                                    modelTick += 1
                                }
                                .font(.caption2)
                            }
                        } else {
                            HStack(spacing: 6) {
                                Button(savedBytes > 0 ? "Resume" : "Get") {
                                    downloadingModelID = spec.id
                                    modelDownloadProgress = Double(savedBytes) / Double(max(1, Int64(spec.sizeMB) * 1024 * 1024))
                                    modelDownloadStatus = savedBytes > 0 ? "Resuming…" : "Starting…"
                                    modelDownloadTask = Task {
                                        do {
                                            _ = try await OnDeviceModelManager.download(spec) { p in
                                                Task { @MainActor in
                                                    modelDownloadProgress = p.fraction
                                                    let recMB = p.bytesReceived / (1024 * 1024)
                                                    let totMB = max(1, p.totalBytes / (1024 * 1024))
                                                    modelDownloadStatus = p.statusMessage ?? "\(recMB) / \(totMB) MB (\(Int(p.fraction * 100))%)"
                                                }
                                            }
                                            store.localAIConfig.selectedLocalModelId = spec.id
                                            localAIMessage = "Downloaded \(spec.name)"
                                        } catch is CancellationError {
                                            localAIMessage = "Paused \(spec.name)"
                                        } catch {
                                            localAIMessage = "Paused — \(error.localizedDescription)"
                                        }
                                        downloadingModelID = nil
                                        modelDownloadTask = nil
                                        modelDownloadStatus = nil
                                        modelTick += 1
                                    }
                                }
                                .buttonStyle(.bordered)
                                .controlSize(.small)
                                .disabled(downloadingModelID != nil)
                                if savedBytes > 0 {
                                    Button("Clear", role: .destructive) {
                                        OnDeviceModelManager.cancelAndClear(spec)
                                        modelTick += 1
                                    }
                                    .font(.caption2)
                                }
                            }
                        }
                    }
                    .padding(.vertical, 2)
                }

                // Technical-only custom server / IP endpoint toggle below on-device models
                if store.isSystemManager && store.showTechnicalDetails {
                    Divider()

                    Toggle(isOn: $store.localAIConfig.useCustomEndpoint) {
                        HStack(spacing: 6) {
                            Text("Custom server / IP endpoint")
                                .font(.caption.weight(.medium))
                            FiInfoTip(text: "Connect to Ollama or llama.cpp on a LAN IP.")
                        }
                    }

                    if store.localAIConfig.useCustomEndpoint {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                ForEach(LocalAIConfig.presetModels, id: \.self) { model in
                                    let selected = store.localAIConfig.model == model
                                    Button {
                                        store.localAIConfig.model = model
                                    } label: {
                                        Text(model)
                                            .font(SpaceMonoFont.regular(size: 11))
                                            .padding(.horizontal, 10)
                                            .padding(.vertical, 5)
                                            .background(selected ? Color.primary : Color.secondary.opacity(0.12))
                                            .foregroundStyle(selected ? Color.fiBackground : Color.primary)
                                            .clipShape(Capsule())
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            .padding(.vertical, 2)
                        }

                        TextField("Endpoint URL", text: $store.localAIConfig.endpointURL, prompt: Text("http://127.0.0.1:11434/v1/chat/completions"))
                            #if os(iOS)
                            .textInputAutocapitalization(.never)
                            .keyboardType(.URL)
                            #endif
                            .autocorrectionDisabled()
                            .font(SpaceMonoFont.regular(size: 11))

                        HStack {
                            Button {
                                isTestingLocalAI = true
                                localAIMessage = nil
                                let cfg = store.localAIConfig
                                Task {
                                    do {
                                        localAIMessage = try await LocalAIExtractor.testConnection(config: cfg)
                                    } catch {
                                        localAIMessage = "Unreachable: \(error.localizedDescription)"
                                    }
                                    isTestingLocalAI = false
                                }
                            } label: {
                                HStack(spacing: 6) {
                                    if isTestingLocalAI { ProgressView().controlSize(.small) }
                                    Text(isTestingLocalAI ? "Testing…" : "Test Local AI")
                                }
                            }
                            .disabled(isTestingLocalAI)
                            Spacer()
                            if let localAIMessage {
                                Text(localAIMessage)
                                    .font(.caption2)
                                    .foregroundStyle(localAIMessage.hasPrefix("Connected") ? Color.green : Color.secondary)
                                    .lineLimit(1)
                            }
                        }
                    }
                }
            }
        } header: {
            Text("Local AI (Offline)")
        }
    }

    // MARK: - Categories Management

    private var categoriesSection: some View {
        Section {
            ForEach(store.activeCategories, id: \.self) { cat in
                HStack {
                    Label(cat, systemImage: ReceiptCategories.iconName(for: cat))
                        .font(.subheadline)
                    Spacer()
                }
                .swipeActions(edge: .trailing) {
                    if cat.lowercased() != "uncategorized" {
                        Button("Delete", role: .destructive) {
                            store.removeCategory(cat)
                        }
                    }
                }
            }
            HStack {
                TextField("Add category…", text: $newCategoryName)
                Button("Add") {
                    let trimmed = newCategoryName.trimmingCharacters(in: .whitespacesAndNewlines)
                    if !trimmed.isEmpty {
                        store.addCustomCategory(trimmed)
                        newCategoryName = ""
                    }
                }
                .disabled(newCategoryName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
            if store.knownMerchants.count >= 2 {
                Button {
                    mergeSelected.removeAll()
                    mergeTargetName = ""
                    showMergeVendors = true
                } label: {
                    Label("Merge Duplicate Vendors", systemImage: "arrow.triangle.merge")
                }
            }
        } header: {
            Text("Categories")
        }
    }

    // MARK: - Admin Team & AI Routing (System Manager only)

    private var teamAndAISection: some View {
        Section {
            HStack(spacing: 6) {
                Label("Stage", systemImage: store.workspaceStage == .live ? "checkmark.shield" : "hammer")
                FiInfoTip(text: "Pilot lets you change Company freely. Go Live locks it.")
                Spacer()
                Text(store.workspaceStage.displayName)
                    .font(.caption.weight(.semibold))
                    .padding(.horizontal, 10)
                    .padding(.vertical, 3)
                    .background(
                        (store.workspaceStage == .live ? Color.green : Color.orange).opacity(0.14),
                        in: Capsule()
                    )
                    .foregroundStyle(store.workspaceStage == .live ? .green : .orange)
            }

            if store.workspaceStage == .pilot {
                if let suggestions = store.frappeSession?.suggestedCompanies, !suggestions.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            ForEach(suggestions, id: \.self) { name in
                                Button {
                                    adminCompanyName = name
                                } label: {
                                    Text(name)
                                        .font(.caption.weight(.medium))
                                        .padding(.horizontal, 10)
                                        .padding(.vertical, 5)
                                        .background(
                                            adminCompanyName == name ? Color.primary : Color.primary.opacity(0.06),
                                            in: Capsule()
                                        )
                                        .foregroundStyle(adminCompanyName == name ? Color.fiBackground : Color.primary)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }

                LabeledContent("Company") {
                    TextField("Company name", text: $adminCompanyName)
                        .multilineTextAlignment(.trailing)
                }

                Button {
                    saveAdminConfig(stage: .live)
                } label: {
                    Label("Go Live (Lock Company)", systemImage: "checkmark.seal.fill")
                        .fontWeight(.semibold)
                        .foregroundStyle(.green)
                }
                .disabled(isSavingConfig || adminCompanyName.trimmingCharacters(in: .whitespaces).isEmpty)
            } else {
                LabeledContent("Company") {
                    Text(store.activeCompanyName)
                        .foregroundStyle(.secondary)
                }
                Button("Switch back to Pilot…") {
                    showUnlockPilotConfirm = true
                }
                .font(.caption)
                .foregroundStyle(.orange)
                .confirmationDialog(
                    "Switch to Pilot mode?",
                    isPresented: $showUnlockPilotConfirm,
                    titleVisibility: .visible
                ) {
                    Button("Switch to Pilot") {
                        saveAdminConfig(stage: .pilot)
                    }
                    Button("Cancel", role: .cancel) {}
                } message: {
                    Text("This unlocks the Company name so you can change it.")
                }
            }

            Picker("Currency", selection: $adminCurrency) {
                Text("ZMW").tag("ZMW")
                Text("USD").tag("USD")
                Text("ZAR").tag("ZAR")
                Text("GBP").tag("GBP")
                Text("EUR").tag("EUR")
            }

            Picker("Team receipts", selection: $adminTeamVisibility) {
                Text("Members see own").tag("own_only")
                Text("Everyone sees all").tag("everyone")
            }

            Picker("AI extraction", selection: $adminAIMode) {
                Text("Shared MCP (1 admin)").tag("shared_mcp")
                Text("Server AI API").tag("server_api")
            }

            if adminAIMode == "server_api" {
                Picker("Provider", selection: $adminAIProvider) {
                    Text("Gemini").tag("gemini")
                    Text("OpenAI").tag("openai")
                    Text("Anthropic").tag("anthropic")
                }
                TextField("Model", text: $adminAIModel)
                    .font(.caption.monospaced())
                SecureField(
                    store.frappeSession?.hasServerAIKey == true ? "API Key (saved — enter to replace)" : "API Key",
                    text: $adminAIKey
                )
            }

            Divider()

            Text("ERPNext Site of Choice")
                .font(.caption.weight(.semibold))
                .foregroundStyle(.secondary)
            TextField("ERPNext URL (e.g. https://erp.company.com)", text: $adminERPNextURL)
                #if os(iOS)
                .textInputAutocapitalization(.never)
                .keyboardType(.URL)
                #endif
                .autocorrectionDisabled()
                .font(.caption)
            TextField("ERPNext Company", text: $adminERPNextCompany)
                .font(.caption)
            TextField("API Key", text: $adminERPNextKey)
                .font(.caption.monospaced())
                .autocorrectionDisabled()
            SecureField(
                store.frappeSession?.hasERPNextCredentials == true ? "API Secret (saved — enter to replace)" : "API Secret",
                text: $adminERPNextSecret
            )
            .font(.caption)
            if store.frappeSession?.hasERPNextCredentials == true {
                Button {
                    isTestingERPNext = true
                    Task {
                        do {
                            let res = try await store.testERPNextConnection()
                            configMessage = "Connected to \(res.url) as \(res.user)"
                        } catch {
                            configMessage = error.localizedDescription
                        }
                        isTestingERPNext = false
                    }
                } label: {
                    Label(isTestingERPNext ? "Testing ERPNext…" : "Test ERPNext Connection", systemImage: "bolt.horizontal.circle")
                        .font(.caption)
                }
                .disabled(isTestingERPNext)
            }

            Button {
                saveAdminConfig()
            } label: {
                HStack {
                    Spacer()
                    if isSavingConfig { ProgressView().controlSize(.small) }
                    Text("Save Team Settings")
                        .fontWeight(.semibold)
                    Spacer()
                }
            }
            .disabled(isSavingConfig || adminCompanyName.trimmingCharacters(in: .whitespaces).isEmpty)

            if let configMessage {
                Text(configMessage)
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        } header: {
            Text("Team & AI")
        } footer: {
            Text("Visible to Admins only.")
        }
    }

    // MARK: - Technical Details Toggle (System Manager only)

    private var technicalToggleSection: some View {
        Section {
            Toggle(isOn: $store.showTechnicalDetails) {
                Label("Show technical details", systemImage: "wrench.and.screwdriver")
            }
        }
    }

    @ViewBuilder
    private var technicalDetailsSection: some View {
        Section("Server & MCP") {
            if let session = store.frappeSession {
                LabeledContent("Server URL") {
                    Text(session.siteURL)
                        .font(.caption.monospaced())
                        .foregroundStyle(.secondary)
                        .textSelection(.enabled)
                }
                LabeledContent("Roles") {
                    Text(session.isSystemManager ? "System Manager" : session.roleLabel)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }

            #if os(macOS)
            Button {
                do {
                    let url = try store.writeDesktopMCPConfig()
                    mcpStatusMessage = "Saved MCP config to \(url.path)"
                } catch {
                    mcpStatusMessage = error.localizedDescription
                }
            } label: {
                Label("Save Local MCP Credentials", systemImage: "key.fill")
            }
            #endif

            Button {
                copyToClipboard(mcpClientJSONSnippet)
                copiedMCPConfig = true
                mcpStatusMessage = "Copied MCP snippet."
            } label: {
                Label(copiedMCPConfig ? "Copied MCP JSON" : "Copy MCP Config", systemImage: copiedMCPConfig ? "checkmark" : "doc.on.doc")
            }

            if let mcpStatusMessage {
                Text(mcpStatusMessage)
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }

        Section("Image Compression") {
            ForEach(CompressionPreset.allCases) { preset in
                Button {
                    store.applyPreset(preset)
                } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(preset.title).font(.subheadline).foregroundStyle(.primary)
                            Text(preset.subtitle).font(.caption).foregroundStyle(.secondary)
                        }
                        Spacer()
                        if store.compressionPreset == preset {
                            Image(systemName: "checkmark.circle.fill").foregroundStyle(.primary)
                        }
                    }
                }
                .buttonStyle(.plain)
            }
        }
    }

    // MARK: - Helpers

    private var mcpClientJSONSnippet: String {
        """
        {
          "mcpServers": {
            "fi-receipts": {
              "command": "\(Self.mcpBinaryPath)"
            }
          }
        }
        """
    }

    private func loadAdminFields() {
        guard let s = store.frappeSession else { return }
        siteURLInput = s.siteURL
        useSelfHosted = s.siteURL.lowercased() != "https://fi.bantoo.app"
        adminCompanyName = s.displayCompanyName
        adminCurrency = s.defaultCurrency
        adminTeamVisibility = s.teamVisibility
        adminAIMode = s.aiMode
        adminAIProvider = s.aiProvider
        adminAIModel = s.aiModel
        adminERPNextURL = s.erpnextURL
        adminERPNextCompany = s.erpnextCompany
    }

    private func performSignIn() {
        isAuthenticating = true
        authMessage = nil
        Task {
            do {
                try await store.signIn(siteURL: siteURLInput, username: username, password: password)
                password = ""
                showAddAccountForm = false
                authMessage = "Signed in to \(store.activeCompanyName)."
                loadAdminFields()
            } catch {
                authMessage = error.localizedDescription
            }
            isAuthenticating = false
        }
    }

    private func saveAdminConfig(stage: WorkspaceStage? = nil) {
        guard let s = store.frappeSession else { return }
        isSavingConfig = true
        configMessage = nil
        Task {
            do {
                try await store.saveCompanySetup(
                    companyName: adminCompanyName,
                    workspaceStage: stage ?? store.workspaceStage,
                    defaultCurrency: adminCurrency,
                    defaultScope: s.defaultScope,
                    teamVisibility: adminTeamVisibility,
                    aiMode: adminAIMode,
                    aiProvider: adminAIProvider,
                    aiModel: adminAIModel,
                    aiAPIKey: adminAIKey.isEmpty ? nil : adminAIKey,
                    erpnextURL: adminERPNextURL,
                    erpnextCompany: adminERPNextCompany,
                    erpnextAPIKey: adminERPNextKey.isEmpty ? nil : adminERPNextKey,
                    erpnextAPISecret: adminERPNextSecret.isEmpty ? nil : adminERPNextSecret
                )
                adminAIKey = ""
                adminERPNextKey = ""
                adminERPNextSecret = ""
                configMessage = stage == .live ? "Now Live!" : (stage == .pilot ? "Switched to Pilot." : "Saved.")
            } catch {
                configMessage = error.localizedDescription
            }
            isSavingConfig = false
        }
    }

    private func copyToClipboard(_ text: String) {
        #if canImport(UIKit)
        UIPasteboard.general.string = text
        #elseif canImport(AppKit)
        NSPasteboard.general.clearContents()
        NSPasteboard.general.setString(text, forType: .string)
        #endif
    }
}
