import CoreImage
import CoreImage.CIFilterBuiltins
import CryptoKit
import Foundation
import ImageIO
import PDFKit
import ReceiptCore
import UniformTypeIdentifiers
#if canImport(Vision)
import Vision
#endif

#if canImport(UIKit)
import UIKit
#elseif canImport(AppKit)
import AppKit
#endif

/// Result returned after preparing a receipt image for low-storage sync & AI OCR.
public struct PreparedReceiptImage: Sendable {
    public let data: Data
    public let originalBytes: Int
    public let compressedBytes: Int
    public let width: Int
    public let height: Int
    public let qualityUsed: Double
    public let format: ImageExportFormat
    public let filter: ImageFilterMode
    public let sha256: String
    public let didAutoCrop: Bool
    public let isLikelyHandwritten: Bool
    public let processingMilliseconds: Int
    public let isBlurry: Bool
    public let hasGlare: Bool
    public let qualityWarning: String?

    public var bytesSaved: Int { max(0, originalBytes - compressedBytes) }
    public var savingsPercent: Int {
        guard originalBytes > 0 else { return 0 }
        return Int(((Double(bytesSaved) / Double(originalBytes)) * 100).rounded())
    }
}

/// Fast CoreImage + ImageIO + Vision pipeline that decodes downsampled, optionally auto-crops
/// document edges, filters, compresses in <=3 steps, and runs offline on-device OCR.
public enum ImagePrepPipeline {
    private static let context = CIContext(options: [.useSoftwareRenderer: false])

    public static func prepare(
        rawData: Data,
        config: CompressionConfig,
        cropRect: CGRect? = nil,
        autoDetectDocumentCrop: Bool = false
    ) -> PreparedReceiptImage? {
        let start = CFAbsoluteTimeGetCurrent()

        // 1. Auto-render PDF invoices if needed, then hardware-subsampled decode.
        let effectiveData: Data
        if rawData.prefix(4) == Data("%PDF".utf8), let pdfJpeg = renderPDFToJPEGData(rawData) {
            effectiveData = pdfJpeg
        } else {
            effectiveData = rawData
        }
        let decodeMax = autoDetectDocumentCrop ? max(2200, config.maxDimension) : config.maxDimension
        guard let decoded = loadDownsampledCIImage(from: effectiveData, maxPixelSize: decodeMax) ?? CIImage(data: effectiveData) else {
            return nil
        }

        return prepare(
            ciImage: decoded,
            originalBytes: rawData.count,
            config: config,
            cropRect: cropRect,
            autoDetectDocumentCrop: autoDetectDocumentCrop,
            startTime: start
        )
    }

    public static func renderPDFToJPEGData(_ pdfData: Data, maxPages: Int = 3) -> Data? {
        guard let doc = PDFDocument(data: pdfData), doc.pageCount > 0 else { return nil }
        let count = min(maxPages, doc.pageCount)
        var pageImages: [CGImage] = []
        for i in 0..<count {
            guard let page = doc.page(at: i) else { continue }
            let bounds = page.bounds(for: .mediaBox)
            let scale = min(2.0, 1400.0 / max(1.0, bounds.width))
            let w = max(1, Int((bounds.width * scale).rounded()))
            let h = max(1, Int((bounds.height * scale).rounded()))
            guard let ctx = CGContext(
                data: nil,
                width: w,
                height: h,
                bitsPerComponent: 8,
                bytesPerRow: w * 4,
                space: CGColorSpaceCreateDeviceRGB(),
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
            ) else { continue }
            ctx.setFillColor(CGColor(red: 1, green: 1, blue: 1, alpha: 1))
            ctx.fill(CGRect(x: 0, y: 0, width: w, height: h))
            ctx.scaleBy(x: scale, y: scale)
            page.draw(with: .mediaBox, to: ctx)
            if let img = ctx.makeImage() { pageImages.append(img) }
        }
        guard !pageImages.isEmpty else { return nil }
        let combined: CGImage?
        if pageImages.count == 1 {
            combined = pageImages[0]
        } else {
            let totalW = pageImages.map(\.width).max() ?? 1
            let totalH = pageImages.reduce(0) { $0 + $1.height }
            guard let ctx = CGContext(
                data: nil,
                width: totalW,
                height: totalH,
                bitsPerComponent: 8,
                bytesPerRow: totalW * 4,
                space: CGColorSpaceCreateDeviceRGB(),
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
            ) else { return nil }
            ctx.setFillColor(CGColor(red: 1, green: 1, blue: 1, alpha: 1))
            ctx.fill(CGRect(x: 0, y: 0, width: totalW, height: totalH))
            var y = totalH
            for img in pageImages {
                y -= img.height
                ctx.draw(img, in: CGRect(x: 0, y: y, width: img.width, height: img.height))
            }
            combined = ctx.makeImage()
        }
        guard let cg = combined else { return nil }
        return encode(cgImage: cg, format: .jpeg, quality: 0.85)
    }

    private static func analyzeQuality(cgImage: CGImage) -> (isBlurry: Bool, hasGlare: Bool, warning: String?) {
        let w = 256
        let h = max(1, Int((256.0 * Double(cgImage.height) / max(1.0, Double(cgImage.width))).rounded()))
        var bytes = [UInt8](repeating: 0, count: w * h)
        guard let ctx = CGContext(
            data: &bytes,
            width: w,
            height: h,
            bitsPerComponent: 8,
            bytesPerRow: w,
            space: CGColorSpaceCreateDeviceGray(),
            bitmapInfo: 0
        ) else {
            return (false, false, nil)
        }
        ctx.draw(cgImage, in: CGRect(x: 0, y: 0, width: w, height: h))
        var glareCount = 0
        for b in bytes where b > 248 { glareCount += 1 }
        var sum = 0.0
        var sumSq = 0.0
        var count = 0
        if h > 2 && w > 2 {
            for y in 1..<(h - 1) {
                for x in 1..<(w - 1) {
                    let idx = y * w + x
                    let lap = 4.0 * Double(bytes[idx]) - Double(bytes[idx - 1]) - Double(bytes[idx + 1]) - Double(bytes[idx - w]) - Double(bytes[idx + w])
                    sum += lap
                    sumSq += lap * lap
                    count += 1
                }
            }
        }
        let mean = count > 0 ? sum / Double(count) : 0.0
        let variance = count > 0 ? (sumSq / Double(count)) - (mean * mean) : 0.0
        let glareRatio = Double(glareCount) / Double(max(1, bytes.count))
        let isBlurry = variance < 110.0
        let hasGlare = glareRatio > 0.35
        let warning: String?
        if isBlurry && hasGlare {
            warning = "Looks blurry with glare — hold steady and tilt away from light."
        } else if isBlurry {
            warning = "Shot looks slightly blurry — hold steady for sharper totals."
        } else if hasGlare {
            warning = "Bright glare detected — tilt slightly away from overhead light."
        } else {
            warning = nil
        }
        return (isBlurry, hasGlare, warning)
    }

    public static func prepare(
        ciImage input: CIImage,
        originalBytes: Int,
        config: CompressionConfig,
        cropRect: CGRect? = nil,
        autoDetectDocumentCrop: Bool = false,
        startTime: CFAbsoluteTime = CFAbsoluteTimeGetCurrent()
    ) -> PreparedReceiptImage? {
        var image = input
        var didAutoCrop = false

        // 2. Explicit normalized crop (origin bottom-left) OR Vision document edge detection.
        if let cropRect, !cropRect.isEmpty {
            let extent = image.extent
            let clamped = CGRect(
                x: extent.origin.x + extent.width * max(0, min(1, cropRect.origin.x)),
                y: extent.origin.y + extent.height * max(0, min(1, cropRect.origin.y)),
                width: extent.width * max(0.05, min(1, cropRect.width)),
                height: extent.height * max(0.05, min(1, cropRect.height))
            ).intersection(extent)
            if !clamped.isEmpty {
                image = image.cropped(to: clamped)
                didAutoCrop = true
            }
        } else if autoDetectDocumentCrop, let cropped = detectAndCropDocument(in: image) {
            image = cropped
            didAutoCrop = true
        }

        // 3. Detect colored/ballpoint ink (handwritten docs/vouchers) so harsh B&W thresholding doesn't wash it out.
        let inkDetected = detectColoredInkOnPaper(in: image)
        let effectiveFilter: ImageFilterMode = (config.filter == .documentBW && inkDetected) ? .enhanced : config.filter
        image = applyFilter(effectiveFilter, to: image)

        // 4. Downscale longest edge to config.maxDimension without upscaling.
        let srcWidth = Int(image.extent.width.rounded())
        let srcHeight = Int(image.extent.height.rounded())
        let target = scaledDimensions(width: srcWidth, height: srcHeight, maxDimension: config.maxDimension)
        if target.width < srcWidth || target.height < srcHeight {
            let scaleX = CGFloat(target.width) / max(1, image.extent.width)
            let scaleY = CGFloat(target.height) / max(1, image.extent.height)
            image = image.transformed(by: CGAffineTransform(scaleX: scaleX, y: scaleY))
        }

        // Normalize origin to (0, 0).
        image = image.transformed(by: CGAffineTransform(translationX: -image.extent.origin.x, y: -image.extent.origin.y))

        guard let cgImage = context.createCGImage(image, from: image.extent) else {
            return nil
        }

        // 5. Fast 2-step adaptive encoding toward config.targetMaxBytes (<=3 encodes total).
        var quality = config.quality
        var encoded = encode(cgImage: cgImage, format: config.format, quality: quality)

        if config.adaptiveStepDown, let first = encoded, first.count > config.targetMaxBytes, quality > 0.45 {
            let ratio = Double(config.targetMaxBytes) / Double(first.count)
            let estimated = max(0.45, min(quality - 0.06, quality * sqrt(ratio) * 0.94))
            quality = estimated
            encoded = encode(cgImage: cgImage, format: config.format, quality: quality)

            if let second = encoded, second.count > config.targetMaxBytes, quality > 0.45 {
                quality = 0.45
                encoded = encode(cgImage: cgImage, format: config.format, quality: quality)
            }
        }

        guard let finalData = encoded else { return nil }
        let hash = SHA256.hash(data: finalData)
            .prefix(8)
            .map { String(format: "%02x", $0) }
            .joined()
        let elapsedMs = max(1, Int(((CFAbsoluteTimeGetCurrent() - startTime) * 1000.0).rounded()))
        let qa = analyzeQuality(cgImage: cgImage)

        return PreparedReceiptImage(
            data: finalData,
            originalBytes: max(originalBytes, finalData.count),
            compressedBytes: finalData.count,
            width: cgImage.width,
            height: cgImage.height,
            qualityUsed: quality,
            format: config.format,
            filter: effectiveFilter,
            sha256: hash,
            didAutoCrop: didAutoCrop,
            isLikelyHandwritten: inkDetected,
            processingMilliseconds: elapsedMs,
            isBlurry: qa.isBlurry,
            hasGlare: qa.hasGlare,
            qualityWarning: qa.warning
        )
    }

    // MARK: - Fast On-Device Vision OCR

    /// Returns normalized top-left `(x, y)` OCR text boxes from Apple Vision for row reconstruction & quality scoring.
    public static func recognizeTextBoxes(in imageData: Data) async -> [RecognizedTextBox] {
        #if canImport(Vision)
        return await Task.detached(priority: .userInitiated) {
            guard let source = CGImageSourceCreateWithData(imageData as CFData, nil),
                  let cgImage = CGImageSourceCreateImageAtIndex(source, 0, nil) else {
                return []
            }
            let request = VNRecognizeTextRequest()
            request.recognitionLevel = .accurate
            request.usesLanguageCorrection = true
            request.automaticallyDetectsLanguage = true

            let handler = VNImageRequestHandler(cgImage: cgImage, options: [:])
            do {
                try handler.perform([request])
            } catch {
                return []
            }
            let observations = request.results ?? []
            return observations.compactMap { obs -> RecognizedTextBox? in
                guard let candidate = obs.topCandidates(1).first else { return nil }
                let b = obs.boundingBox
                // Convert Vision bottom-left origin to top-left origin (`0...1`).
                return RecognizedTextBox(
                    text: candidate.string,
                    minX: Double(b.minX),
                    minY: Double(1.0 - b.maxY),
                    maxX: Double(b.maxX),
                    maxY: Double(1.0 - b.minY),
                    confidence: Double(candidate.confidence)
                )
            }
        }.value
        #else
        return []
        #endif
    }

    /// Runs offline Apple Vision text recognition and reconstructs coordinate-sorted lines.
    public static func recognizeText(in imageData: Data) async -> String {
        let boxes = await recognizeTextBoxes(in: imageData)
        return ReceiptQuickParser.reconstructLines(from: boxes).transcript
    }

    // MARK: - Downsampling & Document Edge Crop

    private static func loadDownsampledCIImage(from rawData: Data, maxPixelSize: Int) -> CIImage? {
        guard let source = CGImageSourceCreateWithData(rawData as CFData, nil) else { return nil }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceShouldCacheImmediately: false,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: max(400, maxPixelSize)
        ]
        guard let cgImage = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else {
            return nil
        }
        return CIImage(cgImage: cgImage)
    }

    private static func detectAndCropDocument(in image: CIImage) -> CIImage? {
        #if canImport(Vision)
        let extent = image.extent
        guard extent.width > 100, extent.height > 100 else { return nil }

        let request = VNDetectRectanglesRequest()
        request.maximumObservations = 1
        request.minimumConfidence = 0.65
        request.minimumAspectRatio = 0.25
        request.maximumAspectRatio = 1.0
        request.minimumSize = 0.30

        let handler = VNImageRequestHandler(ciImage: image, options: [:])
        do {
            try handler.perform([request])
        } catch {
            return nil
        }
        guard let rect = request.results?.first else { return nil }

        // Perspective-correct to a crisp flat rectangle when confidence is high.
        let topLeft = CGPoint(x: extent.origin.x + rect.topLeft.x * extent.width, y: extent.origin.y + rect.topLeft.y * extent.height)
        let topRight = CGPoint(x: extent.origin.x + rect.topRight.x * extent.width, y: extent.origin.y + rect.topRight.y * extent.height)
        let bottomLeft = CGPoint(x: extent.origin.x + rect.bottomLeft.x * extent.width, y: extent.origin.y + rect.bottomLeft.y * extent.height)
        let bottomRight = CGPoint(x: extent.origin.x + rect.bottomRight.x * extent.width, y: extent.origin.y + rect.bottomRight.y * extent.height)

        let correction = CIFilter.perspectiveCorrection()
        correction.inputImage = image
        correction.topLeft = topLeft
        correction.topRight = topRight
        correction.bottomLeft = bottomLeft
        correction.bottomRight = bottomRight
        guard let output = correction.outputImage, output.extent.width > 120, output.extent.height > 120 else {
            return nil
        }
        // Reject tiny/degenerate detections.
        let areaRatio = (output.extent.width * output.extent.height) / max(1, extent.width * extent.height)
        guard areaRatio >= 0.25 && areaRatio <= 0.98 else { return nil }
        return output
        #else
        return nil
        #endif
    }

    // MARK: - Handwritten / Ballpoint Ink Detection

    /// Fast tiny-grid chroma check: returns true when blue/red/purple pen strokes appear on bright paper,
    /// so we preserve them with `.enhanced` instead of washing them out with harsh B&W thresholding.
    public static func detectColoredInkOnPaper(in image: CIImage) -> Bool {
        let extent = image.extent
        guard extent.width > 80, extent.height > 80 else { return false }
        let targetW: CGFloat = 96
        let scale = targetW / extent.width
        let targetH = max(1, (extent.height * scale).rounded())
        let scaled = image
            .transformed(by: CGAffineTransform(translationX: -extent.origin.x, y: -extent.origin.y))
            .transformed(by: CGAffineTransform(scaleX: scale, y: targetH / extent.height))

        let w = Int(targetW)
        let h = Int(targetH)
        var rgba = [UInt8](repeating: 0, count: w * h * 4)
        context.render(
            scaled,
            toBitmap: &rgba,
            rowBytes: w * 4,
            bounds: CGRect(x: 0, y: 0, width: w, height: h),
            format: .RGBA8,
            colorSpace: CGColorSpaceCreateDeviceRGB()
        )

        var brightPaperPixels = 0
        var coloredInkPixels = 0
        for i in stride(from: 0, to: rgba.count, by: 4) {
            let r = Int(rgba[i])
            let g = Int(rgba[i + 1])
            let b = Int(rgba[i + 2])
            let maxC = max(r, max(g, b))
            let minC = min(r, min(g, b))
            let lum = (r * 3 + g * 6 + b) / 10
            if lum >= 175 && (maxC - minC) < 28 {
                brightPaperPixels += 1
            } else if lum >= 35 && lum <= 205 && (maxC - minC) >= 38 {
                // Blue or red/purple ink stroke standing out against white paper
                if b > r + 22 || r > g + 35 {
                    coloredInkPixels += 1
                }
            }
        }
        let total = max(1, w * h)
        let paperRatio = Double(brightPaperPixels) / Double(total)
        let inkRatio = Double(coloredInkPixels) / Double(total)
        return paperRatio >= 0.35 && inkRatio >= 0.008 && inkRatio <= 0.30
    }

    // MARK: - Filters & Encoding

    private static func applyFilter(_ filter: ImageFilterMode, to image: CIImage) -> CIImage {
        switch filter {
        case .original:
            return image
        case .enhanced:
            let controls = CIFilter.colorControls()
            controls.inputImage = image
            controls.contrast = 1.18
            controls.brightness = 0.03
            controls.saturation = 0.92
            return controls.outputImage ?? image
        case .documentBW:
            let mono = CIFilter.photoEffectMono()
            mono.inputImage = image
            let bw = mono.outputImage ?? image

            let controls = CIFilter.colorControls()
            controls.inputImage = bw
            controls.contrast = 1.38
            controls.brightness = 0.06
            controls.saturation = 0.0
            return controls.outputImage ?? bw
        }
    }

    private static func encode(cgImage: CGImage, format: ImageExportFormat, quality: Double) -> Data? {
        let data = NSMutableData()
        let utType: UTType = (format == .heic) ? .heic : .jpeg
        guard let destination = CGImageDestinationCreateWithData(
            data,
            utType.identifier as CFString,
            1,
            nil
        ) else {
            guard format == .heic,
                  let jpegDest = CGImageDestinationCreateWithData(data, UTType.jpeg.identifier as CFString, 1, nil) else {
                return nil
            }
            let opts: [CFString: Any] = [kCGImageDestinationLossyCompressionQuality: quality]
            CGImageDestinationAddImage(jpegDest, cgImage, opts as CFDictionary)
            guard CGImageDestinationFinalize(jpegDest) else { return nil }
            return data as Data
        }

        let options: [CFString: Any] = [
            kCGImageDestinationLossyCompressionQuality: quality
        ]
        CGImageDestinationAddImage(destination, cgImage, options as CFDictionary)
        guard CGImageDestinationFinalize(destination) else { return nil }
        return data as Data
    }

    /// Lowercase SHA-256 hex digest of raw image bytes.
    public static func sha256Hex(of data: Data) -> String {
        let digest = SHA256.hash(data: data)
        return digest.map { String(format: "%02x", $0) }.joined()
    }

    /// Stitches multiple scanned receipt/invoice pages vertically into one continuous JPEG.
    public static func stitchPagesVertically(_ pages: [Data], maxWidth: CGFloat = 1400) -> Data? {
        let decoded = pages.compactMap { loadDownsampledCIImage(from: $0, maxPixelSize: Int(maxWidth)) ?? CIImage(data: $0) }
        guard !decoded.isEmpty else { return nil }
        if decoded.count == 1 { return pages.first }

        let separator: CGFloat = 12
        let scaled: [CIImage] = decoded.map { raw in
            let w = max(1, raw.extent.width)
            let targetW = min(maxWidth, w)
            let scale = targetW / w
            let normalized = raw.transformed(by: CGAffineTransform(translationX: -raw.extent.origin.x, y: -raw.extent.origin.y))
            return normalized.transformed(by: CGAffineTransform(scaleX: scale, y: scale))
        }

        let canvasWidth = scaled.map { $0.extent.width }.max() ?? maxWidth
        let totalHeight = scaled.reduce(CGFloat(0)) { $0 + $1.extent.height } + separator * CGFloat(max(0, scaled.count - 1))

        var composed = CIImage(color: CIColor.white).cropped(to: CGRect(x: 0, y: 0, width: canvasWidth, height: totalHeight))
        var cursorY = totalHeight
        for page in scaled {
            let h = page.extent.height
            let w = page.extent.width
            cursorY -= h
            let xOffset = (canvasWidth - w) / 2.0
            let positioned = page.transformed(by: CGAffineTransform(translationX: xOffset, y: cursorY))
            composed = positioned.composited(over: composed)
            cursorY -= separator
        }

        guard let cg = context.createCGImage(composed, from: CGRect(x: 0, y: 0, width: canvasWidth, height: totalHeight)) else {
            return nil
        }
        return encode(cgImage: cg, format: .jpeg, quality: 0.80)
    }

    public static func platformImage(from data: Data) -> PlatformImage? {
        #if canImport(UIKit)
        return UIImage(data: data)
        #elseif canImport(AppKit)
        return NSImage(data: data)
        #else
        return nil
        #endif
    }
}
