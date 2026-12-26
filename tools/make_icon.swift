#!/usr/bin/env swift
// Draws the Mantissa Android app icon matching the iOS icon (https://github.com/tinylevers/Mantissa/blob/main/tools/make_icon.swift):
// a radical sign over the dotted empty box that marks an unfilled slot in the editor.
//
//   swift tools/make_icon.swift app/src/main/res
//
// Generates:
// - drawable/ic_launcher_background.xml (108dp linear gradient VectorDrawable)
// - mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher_foreground.png (66/108 safe zone + drop shadow)
// - mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher_monochrome.png (Android 13+ themed icon, matching icon-tinted)
// - mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png (legacy rounded-square fallback)
// - mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher_round.png (legacy circular fallback)
// - mipmap-anydpi-v26/ic_launcher.xml and ic_launcher_round.xml

import CoreGraphics
import Foundation
import ImageIO
import UniformTypeIdentifiers

func rgb(_ hex: UInt32, _ alpha: CGFloat = 1) -> CGColor {
  CGColor(
    red: CGFloat((hex >> 16) & 0xFF) / 255,
    green: CGFloat((hex >> 8) & 0xFF) / 255,
    blue: CGFloat(hex & 0xFF) / 255,
    alpha: alpha
  )
}

// Exact iOS light/tinted colors and 1024x1024 artwork coordinates.
let bgTop = rgb(0x1AA79E)
let bgBottom = rgb(0x0B5F63)
let radicalLight = rgb(0xFFFFFF, 1.0)
let boxLight = rgb(0xFFFFFF, 0.78)
let shadowLight = rgb(0x032A2C, 0.35)
let radicalMono = rgb(0xFFFFFF, 1.0)
let boxMono = rgb(0xFFFFFF, 0.70)

let radicalPoints = [
  CGPoint(x: 185, y: 600),
  CGPoint(x: 290, y: 548),
  CGPoint(x: 410, y: 815),
  CGPoint(x: 545, y: 285),
  CGPoint(x: 850, y: 285),
]
let boxRect = CGRect(x: 590, y: 415, width: 215, height: 290)

// Optical center of the radical + dashed box stroke bounding box in 1024-space:
// x: [153, 882] -> 517.5, y: [253, 847] -> 550.0.
let artCenterX: CGFloat = 517.5
let artCenterY: CGFloat = 550.0

struct Density {
  let folder: String
  let adaptivePx: Int
  let legacyPx: Int
}

let densities = [
  Density(folder: "mipmap-mdpi", adaptivePx: 108, legacyPx: 48),
  Density(folder: "mipmap-hdpi", adaptivePx: 162, legacyPx: 72),
  Density(folder: "mipmap-xhdpi", adaptivePx: 216, legacyPx: 96),
  Density(folder: "mipmap-xxhdpi", adaptivePx: 324, legacyPx: 144),
  Density(folder: "mipmap-xxxhdpi", adaptivePx: 432, legacyPx: 192),
]

func drawArtwork(
  in ctx: CGContext,
  canvasSize: CGFloat,
  artworkSpan: CGFloat,
  radicalColor: CGColor,
  boxColor: CGColor,
  shadowColor: CGColor?
) {
  // Top-left coordinate system.
  ctx.saveGState()
  ctx.translateBy(x: 0, y: canvasSize)
  ctx.scaleBy(x: 1, y: -1)

  let scale = artworkSpan / 1024.0
  let offsetX = canvasSize / 2.0 - artCenterX * scale
  let offsetY = canvasSize / 2.0 - artCenterY * scale
  ctx.translateBy(x: offsetX, y: offsetY)
  ctx.scaleBy(x: scale, y: scale)

  // Dashed empty box under the bar.
  ctx.setStrokeColor(boxColor)
  ctx.setLineWidth(30)
  ctx.setLineDash(phase: 0, lengths: [44, 34])
  ctx.setLineCap(.round)
  ctx.addPath(CGPath(roundedRect: boxRect, cornerWidth: 34, cornerHeight: 34, transform: nil))
  ctx.strokePath()
  ctx.setLineDash(phase: 0, lengths: [])

  // Radical sign with optional subtle drop shadow matching iOS.
  if let shadow = shadowColor {
    ctx.setShadow(offset: CGSize(width: 0, height: -14 * scale), blur: 34 * scale, color: shadow)
  }
  ctx.setStrokeColor(radicalColor)
  ctx.setLineWidth(64)
  ctx.setLineCap(.round)
  ctx.setLineJoin(.round)
  ctx.addLines(between: radicalPoints)
  ctx.strokePath()

  ctx.restoreGState()
}

func makeContext(size: Int) -> CGContext {
  let space = CGColorSpaceCreateDeviceRGB()
  return CGContext(
    data: nil,
    width: size,
    height: size,
    bitsPerComponent: 8,
    bytesPerRow: 0,
    space: space,
    bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
  )!
}

func drawBackgroundGradient(in ctx: CGContext, size: CGFloat) {
  let space = CGColorSpaceCreateDeviceRGB()
  let gradient = CGGradient(
    colorsSpace: space,
    colors: [bgTop, bgBottom] as CFArray,
    locations: [0, 1]
  )!
  ctx.saveGState()
  ctx.translateBy(x: 0, y: size)
  ctx.scaleBy(x: 1, y: -1)
  ctx.drawLinearGradient(gradient, start: CGPoint(x: 0, y: 0), end: CGPoint(x: 0, y: size), options: [])
  ctx.restoreGState()
}

func renderAdaptiveForeground(size: Int, monochrome: Bool) -> CGImage {
  let ctx = makeContext(size: size)
  let s = CGFloat(size)
  // Scale 1024-unit artwork into Android's 66/108 safe zone so strokes + caps stay well inside
  // circular, squircle, and rounded-square launcher masks.
  let safeZoneSpan = s * (66.0 / 108.0)
  drawArtwork(
    in: ctx,
    canvasSize: s,
    artworkSpan: safeZoneSpan,
    radicalColor: monochrome ? radicalMono : radicalLight,
    boxColor: monochrome ? boxMono : boxLight,
    shadowColor: monochrome ? nil : shadowLight
  )
  return ctx.makeImage()!
}

func renderLegacyIcon(size: Int, round: Bool) -> CGImage {
  let ctx = makeContext(size: size)
  let s = CGFloat(size)
  let pad = s * 0.04
  let rect = CGRect(x: pad, y: pad, width: s - pad * 2, height: s - pad * 2)

  ctx.saveGState()
  if round {
    ctx.addEllipse(in: rect)
  } else {
    let radius = rect.width * 0.22
    ctx.addPath(CGPath(roundedRect: rect, cornerWidth: radius, cornerHeight: radius, transform: nil))
  }
  ctx.clip()

  drawBackgroundGradient(in: ctx, size: s)
  let artworkSpan = round ? rect.width * 0.86 : rect.width * 0.94
  drawArtwork(
    in: ctx,
    canvasSize: s,
    artworkSpan: artworkSpan,
    radicalColor: radicalLight,
    boxColor: boxLight,
    shadowColor: shadowLight
  )
  ctx.restoreGState()
  return ctx.makeImage()!
}

func writePNG(_ image: CGImage, to url: URL) {
  let destination = CGImageDestinationCreateWithURL(url as CFURL, UTType.png.identifier as CFString, 1, nil)!
  CGImageDestinationAddImage(destination, image, nil)
  guard CGImageDestinationFinalize(destination) else {
    fatalError("could not write \(url.path)")
  }
}

let resPath = CommandLine.arguments.count > 1 ? CommandLine.arguments[1] : "app/src/main/res"
let resDir = URL(fileURLWithPath: resPath, isDirectory: true)
let fm = FileManager.default

// 1. VectorDrawable linear gradient background (108dp x 108dp, #1AA79E -> #0B5F63).
let drawableDir = resDir.appendingPathComponent("drawable", isDirectory: true)
try fm.createDirectory(at: drawableDir, withIntermediateDirectories: true)
let backgroundXml = """
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path android:pathData="M0,0h108v108h-108z">
        <aapt:attr name="android:fillColor">
            <gradient
                android:endX="54"
                android:endY="108"
                android:startX="54"
                android:startY="0"
                android:type="linear">
                <item
                    android:color="#FF1AA79E"
                    android:offset="0" />
                <item
                    android:color="#FF0B5F63"
                    android:offset="1" />
            </gradient>
        </aapt:attr>
    </path>
</vector>
"""
try backgroundXml.write(
  to: drawableDir.appendingPathComponent("ic_launcher_background.xml"),
  atomically: true,
  encoding: .utf8
)

// 2. Adaptive icon descriptors in mipmap-anydpi-v26.
let anydpiDir = resDir.appendingPathComponent("mipmap-anydpi-v26", isDirectory: true)
try fm.createDirectory(at: anydpiDir, withIntermediateDirectories: true)
let adaptiveXml = """
<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@mipmap/ic_launcher_foreground" />
    <monochrome android:drawable="@mipmap/ic_launcher_monochrome" />
</adaptive-icon>
"""
for fileName in ["ic_launcher.xml", "ic_launcher_round.xml"] {
  try adaptiveXml.write(
    to: anydpiDir.appendingPathComponent(fileName),
    atomically: true,
    encoding: .utf8
  )
}

// 3. Density-specific mipmap PNGs (adaptive foreground/monochrome + legacy fallbacks).
for d in densities {
  let dir = resDir.appendingPathComponent(d.folder, isDirectory: true)
  try fm.createDirectory(at: dir, withIntermediateDirectories: true)
  writePNG(
    renderAdaptiveForeground(size: d.adaptivePx, monochrome: false),
    to: dir.appendingPathComponent("ic_launcher_foreground.png")
  )
  writePNG(
    renderAdaptiveForeground(size: d.adaptivePx, monochrome: true),
    to: dir.appendingPathComponent("ic_launcher_monochrome.png")
  )
  writePNG(
    renderLegacyIcon(size: d.legacyPx, round: false),
    to: dir.appendingPathComponent("ic_launcher.png")
  )
  writePNG(
    renderLegacyIcon(size: d.legacyPx, round: true),
    to: dir.appendingPathComponent("ic_launcher_round.png")
  )
}

print("Generated Mantissa Android Adaptive Icon and legacy mipmaps in \(resDir.path)")
