import CoreImage.CIFilterBuiltins
import ReceiptCore
import SwiftUI

#if canImport(UIKit)
import UIKit
#elseif canImport(AppKit)
import AppKit
#endif

#if canImport(UIKit) && canImport(VisionKit) && !targetEnvironment(simulator)
import VisionKit

struct CameraQRScannerView: UIViewControllerRepresentable {
    var onCode: (String) -> Void

    func makeUIViewController(context: Context) -> DataScannerViewController {
        let controller = DataScannerViewController(
            recognizedDataTypes: [.barcode(symbologies: [.qr])],
            qualityLevel: .balanced,
            recognizesMultipleItems: false,
            isHighFrameRateTrackingEnabled: false,
            isHighlightingEnabled: true
        )
        controller.delegate = context.coordinator
        try? controller.startScanning()
        return controller
    }

    func updateUIViewController(_ uiViewController: DataScannerViewController, context: Context) {}

    func makeCoordinator() -> Coordinator { Coordinator(onCode: onCode) }

    final class Coordinator: NSObject, DataScannerViewControllerDelegate {
        let onCode: (String) -> Void
        private var fired = false
        init(onCode: @escaping (String) -> Void) { self.onCode = onCode }

        func dataScanner(_ dataScanner: DataScannerViewController, didAdd addedItems: [RecognizedItem], allItems: [RecognizedItem]) {
            guard !fired else { return }
            for item in addedItems {
                if case .barcode(let barcode) = item, let payload = barcode.payloadStringValue, !payload.isEmpty {
                    fired = true
                    dataScanner.stopScanning()
                    onCode(payload)
                    break
                }
            }
        }
    }
}
#endif

/// Crisp QR code image rendered via CoreImage `CIQRCodeGenerator`.
struct QRCodeImageView: View {
    let payload: String
    var size: CGFloat = 210

    var body: some View {
        Group {
            if let img = makeQRImage() {
                platformSwiftUIImage(img)
                    .interpolation(.none)
                    .resizable()
                    .scaledToFit()
            } else {
                Image(systemName: "qrcode")
                    .font(.system(size: 80))
                    .foregroundStyle(.secondary)
            }
        }
        .frame(width: size, height: size)
        .padding(14)
        .background(Color.white, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(Color.black.opacity(0.08), lineWidth: 0.75)
        )
    }

    private func makeQRImage() -> PlatformImage? {
        let context = CIContext()
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(payload.utf8)
        filter.correctionLevel = "M"
        guard let output = filter.outputImage else { return nil }
        let scaled = output.transformed(by: CGAffineTransform(scaleX: 10, y: 10))
        guard let cg = context.createCGImage(scaled, from: scaled.extent) else { return nil }
        #if canImport(UIKit)
        return UIImage(cgImage: cg)
        #elseif canImport(AppKit)
        return NSImage(cgImage: cg, size: NSSize(width: cg.width, height: cg.height))
        #endif
    }
}

/// Sheet to scan a team/device QR invite (or paste an invite link on Mac / Simulator).
struct QRLinkScannerSheet: View {
    var fallbackSiteURL: String = "https://fi.bantoo.app"
    var onRedeem: (String) async throws -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var manualPayload = ""
    @State private var isRedeeming = false
    @State private var errorMessage: String?

    var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                #if canImport(UIKit) && canImport(VisionKit) && !targetEnvironment(simulator)
                CameraQRScannerView { code in
                    redeem(code)
                }
                .frame(height: 300)
                .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 18, style: .continuous)
                        .strokeBorder(Color.primary.opacity(0.12), lineWidth: 1)
                )
                .padding(.horizontal)
                #else
                VStack(spacing: 10) {
                    Image(systemName: "qrcode.viewfinder")
                        .font(.system(size: 46))
                        .foregroundStyle(.secondary)
                    Text("Paste an invite link or code")
                        .font(.subheadline.weight(.medium))
                    Text("On iPhone or iPad, this opens the camera QR scanner automatically.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 24)
                .background(Color.primary.opacity(0.04), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .padding(.horizontal)
                #endif

                VStack(alignment: .leading, spacing: 8) {
                    TextField("fi://link?site=…&code=…", text: $manualPayload)
                        .textFieldStyle(.roundedBorder)
                        #if os(iOS)
                        .textInputAutocapitalization(.never)
                        #endif
                        .autocorrectionDisabled()

                    Button {
                        redeem(manualPayload)
                    } label: {
                        HStack {
                            if isRedeeming { ProgressView().controlSize(.small) }
                            Text(isRedeeming ? "Connecting…" : "Join Account")
                                .fontWeight(.semibold)
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(.primary)
                    .disabled(isRedeeming || manualPayload.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
                .padding(.horizontal)

                if let errorMessage {
                    Text(errorMessage)
                        .font(.caption)
                        .foregroundStyle(.red)
                        .padding(.horizontal)
                }
                Spacer()
            }
            .padding(.top, 12)
            .navigationTitle("Scan QR")
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
            }
        }
    }

    private func redeem(_ payload: String) {
        guard !isRedeeming else { return }
        isRedeeming = true
        errorMessage = nil
        Task {
            do {
                try await onRedeem(payload)
                dismiss()
            } catch {
                errorMessage = error.localizedDescription
            }
            isRedeeming = false
        }
    }
}

/// Admin sheet to invite a teammate (auto-creating their account if needed) or link another personal device via QR.
struct TeamInviteQRSheet: View {
    @Bindable var store: ReceiptStore
    var selfLinkOnly: Bool = false

    @Environment(\.dismiss) private var dismiss
    @State private var fullName = ""
    @State private var email = ""
    @State private var role = "user"
    @State private var generatedLink: TeamInviteLink?
    @State private var isLoading = false
    @State private var errorMessage: String?
    @State private var copied = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    if let link = generatedLink {
                        VStack(spacing: 14) {
                            QRCodeImageView(payload: link.qrPayload, size: 220)
                            VStack(spacing: 4) {
                                Text(link.companyName)
                                    .font(.headline)
                                Text(link.fullName.isEmpty ? link.user : "\(link.fullName) · \(link.user)")
                                    .font(.subheadline)
                                    .foregroundStyle(.secondary)
                                Label(
                                    link.role == "admin" ? "Admin · expires in \(link.expiresIn / 60) min" : "Member · expires in \(link.expiresIn / 60) min",
                                    systemImage: link.role == "admin" ? "shield" : "person"
                                )
                                .font(.caption)
                                .foregroundStyle(.secondary)
                            }
                            Text("Open Fi on their phone and tap Scan QR.")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                                .multilineTextAlignment(.center)

                            Button {
                                copyString(link.qrPayload)
                                copied = true
                            } label: {
                                Label(copied ? "Link Copied" : "Copy Invite Link", systemImage: copied ? "checkmark" : "doc.on.doc")
                                    .frame(maxWidth: .infinity)
                            }
                            .buttonStyle(.bordered)
                        }
                        .padding()
                    } else if selfLinkOnly {
                        VStack(spacing: 12) {
                            ProgressView()
                            Text("Generating QR code…")
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                        }
                        .padding(.vertical, 48)
                    } else {
                        Form {
                            Section {
                                TextField("Full name", text: $fullName)
                                TextField("Email address", text: $email)
                                    #if os(iOS)
                                    .keyboardType(.emailAddress)
                                    .textInputAutocapitalization(.never)
                                    #endif
                                    .autocorrectionDisabled()
                                Picker("Role", selection: $role) {
                                    Text("Member").tag("user")
                                    Text("Admin").tag("admin")
                                }
                                .pickerStyle(.segmented)
                            } footer: {
                                Text("If they don't have an account yet, Fi creates one automatically and lets them sign in by scanning the QR code.")
                            }

                            Section {
                                Button {
                                    createInvite()
                                } label: {
                                    HStack {
                                        Spacer()
                                        if isLoading { ProgressView().controlSize(.small) }
                                        Label("Create QR Code", systemImage: "qrcode")
                                            .fontWeight(.semibold)
                                        Spacer()
                                    }
                                }
                                .disabled(isLoading || !email.contains("@"))
                            }
                        }
                        .formStyle(.grouped)
                        .frame(minHeight: 320)
                    }

                    if let errorMessage {
                        Text(errorMessage)
                            .font(.caption)
                            .foregroundStyle(.red)
                            .padding(.horizontal)
                    }
                }
            }
            .navigationTitle(selfLinkOnly ? "Link Device" : "Invite Member")
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Done") { dismiss() }
                }
            }
            .task {
                if selfLinkOnly && generatedLink == nil {
                    isLoading = true
                    do {
                        generatedLink = try await store.generateSelfDeviceLink()
                    } catch {
                        errorMessage = error.localizedDescription
                    }
                    isLoading = false
                }
            }
        }
    }

    private func createInvite() {
        isLoading = true
        errorMessage = nil
        Task {
            do {
                generatedLink = try await store.generateTeamInvite(email: email, fullName: fullName, role: role)
            } catch {
                errorMessage = error.localizedDescription
            }
            isLoading = false
        }
    }

    private func copyString(_ value: String) {
        #if canImport(UIKit)
        UIPasteboard.general.string = value
        #elseif canImport(AppKit)
        NSPasteboard.general.clearContents()
        NSPasteboard.general.setString(value, forType: .string)
        #endif
    }
}

/// Shown to the first System Manager on a site until they confirm their Company Name & defaults.
struct FirstAdminCompanySetupCard: View {
    @Bindable var store: ReceiptStore

    @State private var companyName = ""
    @State private var currency = "ZMW"
    @State private var isSaving = false
    @State private var errorMessage: String?

    var body: some View {
        Section {
            VStack(alignment: .leading, spacing: 10) {
                Label("Confirm your company", systemImage: "building.2")
                    .font(.headline)
                Text("Shown across your team's app instead of server links.")
                    .font(.caption)
                    .foregroundStyle(.secondary)

                TextField("Company name", text: $companyName)
                    .textFieldStyle(.roundedBorder)

                if let suggestions = store.frappeSession?.suggestedCompanies, !suggestions.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(suggestions, id: \.self) { name in
                                Button(name) {
                                    companyName = name
                                }
                                .font(.caption.weight(.medium))
                                .padding(.horizontal, 10)
                                .padding(.vertical, 5)
                                .background(
                                    companyName == name ? Color.primary : Color.primary.opacity(0.08),
                                    in: Capsule()
                                )
                                .foregroundStyle(companyName == name ? Color.fiBackground : Color.primary)
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }

                HStack {
                    Picker("Currency", selection: $currency) {
                        Text("ZMW").tag("ZMW")
                        Text("USD").tag("USD")
                        Text("ZAR").tag("ZAR")
                        Text("GBP").tag("GBP")
                        Text("EUR").tag("EUR")
                    }
                    .frame(maxWidth: 160)

                    Spacer()

                    Button {
                        save()
                    } label: {
                        HStack(spacing: 6) {
                            if isSaving { ProgressView().controlSize(.small) }
                            Text("Save")
                                .fontWeight(.semibold)
                        }
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(.primary)
                    .disabled(isSaving || companyName.trimmingCharacters(in: .whitespaces).isEmpty)
                }

                if let errorMessage {
                    Text(errorMessage)
                        .font(.caption)
                        .foregroundStyle(.red)
                }
            }
            .padding(.vertical, 4)
        }
        .onAppear {
            if let s = store.frappeSession {
                companyName = s.displayCompanyName
                currency = s.defaultCurrency
            }
        }
    }

    private func save() {
        guard let s = store.frappeSession else { return }
        isSaving = true
        errorMessage = nil
        Task {
            do {
                try await store.saveCompanySetup(
                    companyName: companyName,
                    defaultCurrency: currency,
                    defaultScope: s.defaultScope,
                    teamVisibility: s.teamVisibility,
                    aiMode: s.aiMode,
                    aiProvider: s.aiProvider,
                    aiModel: s.aiModel
                )
            } catch {
                errorMessage = error.localizedDescription
            }
            isSaving = false
        }
    }
}
