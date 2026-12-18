package nu.vandael.minnodo.ui.settings

import android.annotation.SuppressLint
import android.content.Context
import androidx.annotation.RawRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.mikepenz.aboutlibraries.ui.compose.android.produceLibraries
import com.mikepenz.aboutlibraries.ui.compose.m3.LibrariesContainer
import com.mikepenz.aboutlibraries.ui.compose.style.LibraryActionBadges
import com.mikepenz.aboutlibraries.ui.compose.variant.LibraryDetailMode
import nu.vandael.minnodo.ui.R

/**
 * The list of the app's libraries that the AboutLibraries plugin makes in the app, or 0 when the
 * app does not apply it (docs/android.md#building-an-app-from-these-libraries). It is looked up by
 * name, as it is the app's resource and not the library's.
 */
@RawRes
@SuppressLint("DiscouragedApi")
internal fun licensesResource(context: Context): Int = context.resources.getIdentifier("aboutlibraries", "raw", context.packageName)

/** The libraries the app uses and their licences, from [licensesResource]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LicensesScreen(
    @RawRes resource: Int,
    onBack: () -> Unit,
) {
    val libraries by produceLibraries(resource)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.minnodo_licenses)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.minnodo_ic_back), contentDescription = stringResource(R.string.minnodo_back))
                    }
                },
            )
        },
    ) { padding ->
        // The library's own texts are in English only.
        LibrariesContainer(
            libraries,
            Modifier.fillMaxSize(),
            contentPadding = padding,
            actionLabels =
            LibraryActionBadges(
                source = stringResource(R.string.minnodo_license_source),
                website = stringResource(R.string.minnodo_license_website),
                sponsor = stringResource(R.string.minnodo_license_sponsor),
                viewLicense = stringResource(R.string.minnodo_license_view),
            ),
            detailMode = LibraryDetailMode.Sheet,
        )
    }
}
