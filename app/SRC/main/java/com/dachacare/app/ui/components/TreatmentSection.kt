package com.dachacare.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dachacare.app.R
import com.dachacare.app.data.Treatment
import com.dachacare.app.ui.theme.NightSurface
import com.dachacare.app.ui.theme.SageLight
import com.dachacare.app.ui.theme.SagePrimary
import com.dachacare.app.ui.theme.SoftError
import com.dachacare.app.ui.theme.TextPrimary
import com.dachacare.app.ui.theme.TextSecondary
import com.dachacare.app.ui.theme.WarmGold
import com.dachacare.app.util.treatmentPurposeIcon
import com.dachacare.app.util.treatmentPurposeTitle

@Composable
fun TreatmentCard(
    treatment: Treatment,
    onApply: ((Treatment) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val accent = when (treatment.purpose) {
        "pests" -> WarmGold
        "diseases" -> SoftError
        else -> SagePrimary
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = NightSurface)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    painter = painterResource(treatmentPurposeIcon(treatment.purpose)),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = accent
                )
                Text(
                    text = treatmentPurposeTitle(treatment.purpose),
                    color = accent,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (treatment.target.isNotBlank()) {
                IconLabel(R.drawable.ic_info, "Цель: ${treatment.target}", color = TextPrimary)
            }
            if (treatment.product.isNotBlank()) {
                IconLabel(R.drawable.ic_flask, "Чем обработать: ${treatment.product}", color = SageLight)
            }
            if (treatment.timing.isNotBlank()) {
                IconLabel(R.drawable.ic_calendar, "Когда: ${treatment.timing}", color = TextSecondary)
            }
            if (treatment.notes.isNotBlank()) {
                Text(
                    text = treatment.notes,
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (onApply != null) {
                Button(onClick = { onApply(treatment) }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.size(6.dp))
                    Text("Подставить в обработку")
                }
            }
        }
    }
}
