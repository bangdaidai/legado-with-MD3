package io.legado.app.ui.config.themeConfig

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.legado.app.constant.EventBus
import io.legado.app.domain.model.settings.parseContainerNineSlice
import io.legado.app.help.LauncherIconHelp
import io.legado.app.help.config.ThemeConfigStore
import io.legado.app.ui.widget.components.NinePatchEditorDialog
import io.legado.app.utils.MD5Utils
import io.legado.app.utils.postEvent
import io.legado.app.utils.takePersistablePermissionSafely
import io.legado.app.utils.toastOnUi
import kotlinx.coroutines.flow.collectLatest
import org.koin.androidx.compose.koinViewModel
import java.io.File

@Composable
fun ThemeConfigRouteScreen(
    onBackClick: () -> Unit,
    onNavigateToCustomTheme: () -> Unit,
    onNavigateToThemeManage: () -> Unit,
    viewModel: ThemeConfigViewModel = koinViewModel(),
    useNavigationRail: Boolean = false,
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingNavigationDestination by remember { mutableStateOf<String?>(null) }
    var pendingBackgroundDark by remember { mutableStateOf(false) }
    var pendingContainerBackground by remember { mutableStateOf<ContainerBackgroundTarget?>(null) }
    var pendingUseFilePicker by remember { mutableStateOf(false) }
    // 图片落盘完成后待弹出的九宫格切图编辑器（与高亮背景图共用同一对话框与规则）
    var pendingNinePatchEditor by remember {
        mutableStateOf<ThemeConfigEffect.OpenContainerNinePatchEditor?>(null)
    }

    val fontFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            uri.takePersistablePermissionSafely(context, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            viewModel.onIntent(ThemeConfigIntent.SetFontFolder(uri.toString()))
        }
    }
    val navigationIconLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        val destination = pendingNavigationDestination
        pendingNavigationDestination = null
        if (uri != null && destination != null) {
            runCatching {
                val iconDir = File(context.filesDir, "nav_icons").apply { mkdirs() }
                // SVG 需要保留 .svg 后缀，渲染时据此决定是否跟随主题着色
                val isSvg = context.contentResolver.getType(uri) == "image/svg+xml" ||
                        uri.toString().endsWith(".svg", ignoreCase = true)
                val input = context.contentResolver.openInputStream(uri)
                val destinationFile = if (input != null) {
                    // 以内容摘要命名：同一张图重复选择命中同一路径，不同图片路径不同，
                    // 避免覆盖固定文件名导致 Coil 缓存到旧图、修改后无法即时生效。
                    val digest = input.use(MD5Utils::md5Encode)
                    val file = File(iconDir, "$digest.${if (isSvg) "svg" else "png"}")
                    if (!file.exists()) {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            file.outputStream().use(stream::copyTo)
                        }
                    }
                    file
                } else {
                    return@runCatching
                }
                viewModel.onIntent(
                    ThemeConfigIntent.SelectNavigationIcon(
                        destination = destination,
                        path = destinationFile.absolutePath,
                    )
                )
            }
        }
    }
    val backgroundImageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            pendingContainerBackground?.let { target ->
                viewModel.onIntent(ThemeConfigIntent.SelectContainerBackground(target, pendingBackgroundDark, uri.toString()))
                pendingContainerBackground = null
            } ?: viewModel.onIntent(ThemeConfigIntent.SelectBackground(uri.toString(), pendingBackgroundDark))
        }
    }
    val backgroundImageFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingContainerBackground?.let { target ->
                viewModel.onIntent(ThemeConfigIntent.SelectContainerBackground(target, pendingBackgroundDark, uri.toString()))
                pendingContainerBackground = null
            } ?: viewModel.onIntent(ThemeConfigIntent.SelectBackground(uri.toString(), pendingBackgroundDark))
        }
    }

    LaunchedEffect(Unit) {
        viewModel.effects.collectLatest { effect ->
            when (effect) {
                ThemeConfigEffect.ApplyDayNight -> ThemeConfigStore.applyDayNightLive()
                ThemeConfigEffect.NotifyMain -> postEvent(EventBus.NOTIFY_MAIN, true)
                is ThemeConfigEffect.ChangeLauncherIcon ->
                    LauncherIconHelp.changeIcon(effect.value)
                ThemeConfigEffect.OpenFontFolder -> fontFolderLauncher.launch(null)
                is ThemeConfigEffect.OpenNavigationIcon -> {
                    pendingNavigationDestination = effect.destination
                    navigationIconLauncher.launch("image/*")
                }
                is ThemeConfigEffect.OpenBackgroundImage -> {
                    pendingContainerBackground = null
                    pendingBackgroundDark = effect.dark
                    pendingUseFilePicker = effect.useFilePicker
                    if (effect.useFilePicker) {
                        backgroundImageFileLauncher.launch(arrayOf("image/*"))
                    } else {
                        backgroundImageLauncher.launch("image/*")
                    }
                }
                is ThemeConfigEffect.OpenContainerBackgroundImage -> {
                    pendingContainerBackground = effect.target
                    pendingBackgroundDark = effect.dark
                    pendingUseFilePicker = effect.useFilePicker
                    if (effect.useFilePicker) {
                        backgroundImageFileLauncher.launch(arrayOf("image/*"))
                    } else {
                        backgroundImageLauncher.launch("image/*")
                    }
                }
                is ThemeConfigEffect.OpenContainerNinePatchEditor -> {
                    pendingNinePatchEditor = effect
                }
                is ThemeConfigEffect.ShowToast -> context.toastOnUi(effect.stringRes)
            }
        }
    }

    // 容器背景图九宫格切图编辑器：与高亮背景图同一对话框。
    // 初始线位置优先回读上次保存的切分线（重开编辑场景），
    // 其次取 .9.png 引导线自动探测值，都没有时用对半偏内的默认线。
    val ninePatchEditor = pendingNinePatchEditor
    val ninePatchInitial = remember(ninePatchEditor, state.theme) {
        val editor = ninePatchEditor
        val saved = editor?.let { e ->
            parseContainerNineSlice(
                state.theme.run {
                    when {
                        e.target == ContainerBackgroundTarget.LargeContainer && e.dark ->
                            largeContainerNineSliceDark
                        e.target == ContainerBackgroundTarget.LargeContainer ->
                            largeContainerNineSliceLight
                        e.dark -> itemNineSliceDark
                        else -> itemNineSliceLight
                    }
                }
            )
        }
        val auto = editor?.imagePath
            ?.let { io.legado.app.feature.reader.platform.ReaderTextBackgroundLoader.nineSliceFractions(it) }
        floatArrayOf(
            saved?.leftX ?: auto?.left ?: 0.25f,
            saved?.rightX ?: auto?.let { 1f - it.right } ?: 0.75f,
            saved?.topY ?: auto?.top ?: 0.25f,
            saved?.bottomY ?: auto?.let { 1f - it.bottom } ?: 0.75f,
        )
    }
    NinePatchEditorDialog(
        show = ninePatchEditor != null,
        imagePath = ninePatchEditor?.imagePath.orEmpty(),
        initialLeft = ninePatchInitial[0],
        initialRight = ninePatchInitial[1],
        initialTop = ninePatchInitial[2],
        initialBottom = ninePatchInitial[3],
        onDismissRequest = { pendingNinePatchEditor = null },
        onSave = { left, right, top, bottom ->
            ninePatchEditor?.let { editor ->
                viewModel.onIntent(
                    ThemeConfigIntent.SaveContainerBackgroundNineSlice(
                        target = editor.target,
                        dark = editor.dark,
                        left = left,
                        right = right,
                        top = top,
                        bottom = bottom,
                    )
                )
            }
            pendingNinePatchEditor = null
        },
    )

    ThemeConfigScreen(
        state = state,
        onIntent = viewModel::onIntent,
        onBackClick = onBackClick,
        onNavigateToCustomTheme = onNavigateToCustomTheme,
        onNavigateToThemeManage = onNavigateToThemeManage,
        useNavigationRail = useNavigationRail,
    )
}
