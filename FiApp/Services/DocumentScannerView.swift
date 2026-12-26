import SwiftUI

#if canImport(UIKit) && canImport(VisionKit) && !targetEnvironment(simulator)
import VisionKit

/// Native iOS document scanner using VisionKit with automatic edge detection & deskewing.
public struct DocumentScannerView: UIViewControllerRepresentable {
    public var onScan: ([Data]) -> Void
    public var onCancel: () -> Void

    public init(onScan: @escaping ([Data]) -> Void, onCancel: @escaping () -> Void) {
        self.onScan = onScan
        self.onCancel = onCancel
    }

    public func makeUIViewController(context: Context) -> VNDocumentCameraViewController {
        let controller = VNDocumentCameraViewController()
        controller.delegate = context.coordinator
        return controller
    }

    public func updateUIViewController(_ uiViewController: VNDocumentCameraViewController, context: Context) {}

    public func makeCoordinator() -> Coordinator {
        Coordinator(onScan: onScan, onCancel: onCancel)
    }

    public final class Coordinator: NSObject, VNDocumentCameraViewControllerDelegate {
        let onScan: ([Data]) -> Void
        let onCancel: () -> Void

        init(onScan: @escaping ([Data]) -> Void, onCancel: @escaping () -> Void) {
            self.onScan = onScan
            self.onCancel = onCancel
        }

        public func documentCameraViewController(
            _ controller: VNDocumentCameraViewController,
            didFinishWith scan: VNDocumentCameraScan
        ) {
            var pages: [Data] = []
            for index in 0..<scan.pageCount {
                if let jpeg = scan.imageOfPage(at: index).jpegData(compressionQuality: 0.92) {
                    pages.append(jpeg)
                }
            }
            onScan(pages)
        }

        public func documentCameraViewControllerDidCancel(_ controller: VNDocumentCameraViewController) {
            onCancel()
        }

        public func documentCameraViewController(
            _ controller: VNDocumentCameraViewController,
            didFailWithError error: Error
        ) {
            onCancel()
        }
    }
}
#else
/// Graceful fallback for Simulator, SwiftUI Previews, and macOS where hardware camera scanning is unavailable.
public struct DocumentScannerView: View {
    public var onScan: ([Data]) -> Void
    public var onCancel: () -> Void

    public init(onScan: @escaping ([Data]) -> Void, onCancel: @escaping () -> Void) {
        self.onScan = onScan
        self.onCancel = onCancel
    }

    public var body: some View {
        NavigationStack {
            ContentUnavailableView(
                "Camera Scanner Ready on Device",
                systemImage: "doc.viewfinder",
                description: Text("Run Fi on an iPhone or iPad to use VisionKit auto edge-detection. Use a sample receipt or Photos in Preview/Simulator.")
            )
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close", action: onCancel)
                }
            }
        }
    }
}
#endif
