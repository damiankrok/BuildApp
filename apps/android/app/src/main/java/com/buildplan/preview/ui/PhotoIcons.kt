package com.buildplan.preview.ui

import androidx.compose.ui.graphics.vector.ImageVector

/** The photos' own marks, in the shell's outline grammar. */
internal object PhotoIcons {
    /** Pictures already on the phone: a hill and a sun in a frame. */
    val picture: ImageVector by lazy {
        ShellIcons.outline("Picture") {
            moveTo(3.5f, 5f); lineTo(20.5f, 5f); lineTo(20.5f, 19f); lineTo(3.5f, 19f); close()
            moveTo(3.5f, 16f); lineTo(9f, 11f); lineTo(13.5f, 15.5f); lineTo(16f, 13.2f); lineTo(20.5f, 17f)
            moveTo(16.6f, 9f); curveTo(16.6f, 9.8f, 16f, 10.4f, 15.2f, 10.4f); curveTo(14.4f, 10.4f, 13.8f, 9.8f, 13.8f, 9f)
            curveTo(13.8f, 8.2f, 14.4f, 7.6f, 15.2f, 7.6f); curveTo(16f, 7.6f, 16.6f, 8.2f, 16.6f, 9f); close()
        }
    }

    /** What was copied elsewhere: a board with its clip. */
    val paste: ImageVector by lazy {
        ShellIcons.outline("Paste") {
            moveTo(9f, 5f); lineTo(5.5f, 5f); lineTo(5.5f, 20.5f); lineTo(18.5f, 20.5f); lineTo(18.5f, 5f); lineTo(15f, 5f)
            moveTo(9f, 3.5f); lineTo(15f, 3.5f); lineTo(15f, 7f); lineTo(9f, 7f); close()
        }
    }

    /** Four marks on a leaning wall. */
    val corners: ImageVector by lazy {
        ShellIcons.outline("Corners") {
            moveTo(6f, 6f); lineTo(18f, 8f); lineTo(18f, 17f); lineTo(6f, 19f); close()
            for ((x, y) in listOf(6f to 6f, 18f to 8f, 18f to 17f, 6f to 19f)) {
                moveTo(x - 2.4f, y); lineTo(x + 2.4f, y); moveTo(x, y - 2.4f); lineTo(x, y + 2.4f)
            }
        }
    }

    /** A cable round a corner, a box at its end. */
    val cable: ImageVector by lazy {
        ShellIcons.outline("Cable") {
            moveTo(4f, 5f); lineTo(4f, 11f); curveTo(4f, 13f, 5f, 14f, 7f, 14f); lineTo(15f, 14f)
            moveTo(15f, 10.5f); lineTo(20.5f, 10.5f); lineTo(20.5f, 17.5f); lineTo(15f, 17.5f); close()
        }
    }

    /** A wall seen through. */
    val through: ImageVector by lazy {
        ShellIcons.outline("Through") {
            moveTo(3.5f, 8f); lineTo(3.5f, 4f); lineTo(7.5f, 4f)
            moveTo(16.5f, 4f); lineTo(20.5f, 4f); lineTo(20.5f, 8f)
            moveTo(20.5f, 16f); lineTo(20.5f, 20f); lineTo(16.5f, 20f)
            moveTo(7.5f, 20f); lineTo(3.5f, 20f); lineTo(3.5f, 16f)
            moveTo(9f, 4.5f); lineTo(9f, 12f); lineTo(15f, 12f); lineTo(15f, 19.5f)
        }
    }

    val note: ImageVector by lazy {
        ShellIcons.outline("Note") {
            moveTo(4.5f, 19.5f); lineTo(5.5f, 15f); lineTo(16f, 4.5f); lineTo(19.5f, 8f); lineTo(9f, 18.5f); close()
            moveTo(13.5f, 7f); lineTo(17f, 10.5f)
        }
    }

    val search: ImageVector by lazy {
        ShellIcons.outline("Search") {
            moveTo(16.5f, 10.5f); curveTo(16.5f, 13.8f, 13.8f, 16.5f, 10.5f, 16.5f); curveTo(7.2f, 16.5f, 4.5f, 13.8f, 4.5f, 10.5f)
            curveTo(4.5f, 7.2f, 7.2f, 4.5f, 10.5f, 4.5f); curveTo(13.8f, 4.5f, 16.5f, 7.2f, 16.5f, 10.5f); close()
            moveTo(15f, 15f); lineTo(20f, 20f)
        }
    }
}
