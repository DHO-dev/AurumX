package com.example.desktop.tray

import java.awt.Color
import java.awt.Desktop
import java.awt.Graphics2D
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.RenderingHints
import java.awt.SystemTray
import java.awt.Toolkit
import java.awt.TrayIcon
import java.awt.datatransfer.StringSelection
import java.awt.image.BufferedImage
import java.io.File
import java.io.RandomAccessFile
import java.net.URI
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.util.Date
import javax.imageio.ImageIO
import javax.swing.JOptionPane
import javax.swing.SwingUtilities

object DesktopNotifier {
    @Volatile
    private var trayIcon: TrayIcon? = null
    private var instanceChannel: FileChannel? = null
    private var instanceLock: FileLock? = null

    fun tryAcquireInstanceLock(dataDir: File): Boolean {
        return runCatching {
            dataDir.mkdirs()
            val lockFile = File(dataDir, "instance.lock")
            val ch = RandomAccessFile(lockFile, "rw").channel
            val lock = ch.tryLock()
            if (lock == null) {
                ch.close()
                false
            } else {
                instanceChannel = ch
                instanceLock = lock
                true
            }
        }.getOrDefault(true)
    }

    fun releaseInstanceLock() {
        runCatching { instanceLock?.release() }
        runCatching { instanceChannel?.close() }
        instanceLock = null
        instanceChannel = null
    }

    fun recordAndShowFatalError(crashFile: File, throwable: Throwable) {
        val text = buildString {
            appendLine("=== XauCore Desktop Crash (${Date()}) ===")
            appendLine("OS: ${System.getProperty("os.name")} ${System.getProperty("os.version")} (${System.getProperty("os.arch")})")
            appendLine("Java: ${System.getProperty("java.version")} (${System.getProperty("java.vendor")})")
            appendLine(throwable.stackTraceToString())
        }
        runCatching {
            crashFile.parentFile?.mkdirs()
            crashFile.writeText(text, Charsets.UTF_8)
        }
        runCatching {
            val show = {
                JOptionPane.showMessageDialog(
                    null,
                    "Une erreur est survenue au démarrage de XauCore :\n${throwable.message ?: throwable.javaClass.simpleName}\n\nJournal : ${crashFile.absolutePath}",
                    "XauCore — Erreur",
                    JOptionPane.ERROR_MESSAGE
                )
            }
            if (SwingUtilities.isEventDispatchThread()) show() else SwingUtilities.invokeAndWait(show)
        }
    }

    fun showAlreadyRunningNotice() {
        runCatching {
            JOptionPane.showMessageDialog(
                null,
                "XauCore Desktop est déjà en cours d'exécution.\nVérifiez la zone de notification près de l'horloge Windows.",
                "XauCore déjà ouvert",
                JOptionPane.INFORMATION_MESSAGE
            )
        }
    }

    fun updateTrayTooltip(text: String) {
        val icon = trayIcon ?: return
        runCatching { icon.toolTip = text.take(120) }
    }

    fun copyToClipboard(text: String) {
        runCatching {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
        }
    }

    fun loadAppImage(): BufferedImage {
        val fromRes = DesktopNotifier::class.java.getResourceAsStream("/xaucore_bull.png")
            ?.use { runCatching { ImageIO.read(it) }.getOrNull() }
        if (fromRes != null) return fromRes

        // Fallback drawn emblem (black/green/red bull bar motif)
        val img = BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB)
        val g: Graphics2D = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = Color(0x05, 0x07, 0x08)
        g.fillRoundRect(0, 0, 64, 64, 14, 14)
        g.color = Color(0x00, 0xE6, 0x76)
        g.fillRect(14, 24, 10, 26)
        g.fillRect(28, 12, 10, 38)
        g.color = Color(0xFF, 0x3B, 0x5C)
        g.fillRect(42, 30, 10, 20)
        g.dispose()
        return img
    }

    fun installTray(onOpen: () -> Unit, onRefresh: () -> Unit, onQuit: () -> Unit) {
        if (!SystemTray.isSupported() || trayIcon != null) return
        runCatching {
            val menu = PopupMenu().apply {
                add(MenuItem("Ouvrir XauCore").apply { addActionListener { onOpen() } })
                add(MenuItem("Actualiser maintenant").apply { addActionListener { onRefresh() } })
                addSeparator()
                add(MenuItem("Quitter").apply { addActionListener { onQuit() } })
            }
            val icon = TrayIcon(loadAppImage(), "XauCore — Terminal XAUUSD", menu).apply {
                isImageAutoSize = true
                addActionListener { onOpen() }
            }
            SystemTray.getSystemTray().add(icon)
            trayIcon = icon
        }
    }

    fun uninstallTray() {
        val icon = trayIcon ?: return
        runCatching {
            SystemTray.getSystemTray().remove(icon)
        }
        trayIcon = null
    }

    fun notify(title: String, body: String, soundEnabled: Boolean = true, isWarning: Boolean = false) {
        if (soundEnabled) {
            runCatching { Toolkit.getDefaultToolkit().beep() }
        }
        val icon = trayIcon ?: return
        runCatching {
            val msgType = if (isWarning) TrayIcon.MessageType.WARNING else TrayIcon.MessageType.INFO
            icon.displayMessage(title, body, msgType)
        }
    }

    fun openExternalUrl(url: String) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        runCatching {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().browse(URI(url))
            }
        }
    }

    fun openDirectory(dir: File) {
        runCatching {
            dir.mkdirs()
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(dir)
            }
        }
    }
}
