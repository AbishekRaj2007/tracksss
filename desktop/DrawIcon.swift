import AppKit

let directory = URL(fileURLWithPath: CommandLine.arguments[1], isDirectory: true)
try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
let sizes = [16, 32, 128, 256, 512]
for size in sizes {
    for scale in [1, 2] {
        let pixels = size * scale
        let bitmap = NSBitmapImageRep(
            bitmapDataPlanes: nil, pixelsWide: pixels, pixelsHigh: pixels, bitsPerSample: 8, samplesPerPixel: 4,
            hasAlpha: true, isPlanar: false, colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0
        )!
        NSGraphicsContext.saveGraphicsState()
        NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: bitmap)
        let canvas = NSAffineTransform()
        canvas.scale(by: CGFloat(pixels) / 512)
        canvas.concat()
        let tile = NSBezierPath(roundedRect: CGRect(x: 38, y: 38, width: 436, height: 436), xRadius: 100, yRadius: 100)
        NSGradient(
            starting: NSColor(srgbRed: 0.28, green: 0.23, blue: 0.38, alpha: 1),
            ending: NSColor(srgbRed: 0.11, green: 0.09, blue: 0.15, alpha: 1)
        )!.draw(in: tile, angle: -70)
        let line = NSBezierPath()
        line.move(to: CGPoint(x: 130, y: 175))
        line.curve(to: CGPoint(x: 254, y: 253),
                   controlPoint1: CGPoint(x: 190, y: 175), controlPoint2: CGPoint(x: 204, y: 253))
        line.curve(to: CGPoint(x: 366, y: 327),
                   controlPoint1: CGPoint(x: 307, y: 253), controlPoint2: CGPoint(x: 320, y: 327))
        line.lineWidth = 25
        line.lineCapStyle = .round
        NSColor(srgbRed: 0.78, green: 0.70, blue: 0.94, alpha: 1).setStroke()
        line.stroke()
        NSGraphicsContext.restoreGraphicsState()
        let suffix = scale == 2 ? "@2x" : ""
        try bitmap.representation(using: .png, properties: [:])!
            .write(to: directory.appendingPathComponent("icon_\(size)x\(size)\(suffix).png"))
    }
}
