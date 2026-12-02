package com.example.studymind_frontend.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

val StudyMindShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),      // Chips, status badges
    medium = RoundedCornerShape(12.dp),     // Inputs, banners, buttons
    large = RoundedCornerShape(16.dp),      // Document/Conversation cards
    extraLarge = RoundedCornerShape(20.dp)  // Modal Bottom Sheets, Dialogs
)
