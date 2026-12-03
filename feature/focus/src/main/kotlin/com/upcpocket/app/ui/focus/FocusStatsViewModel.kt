package com.upcpocket.app.ui.focus

import androidx.lifecycle.ViewModel
import com.upcpocket.app.domain.FocusRecord
import com.upcpocket.app.domain.FocusStats
import com.upcpocket.app.focus.FocusService
import kotlinx.coroutines.flow.StateFlow

/**
 * 统计页的数据源。只吐原始记录，具体怎么汇总交给纯函数 [FocusStats] ——
 * 这样统计口径能被单测覆盖，界面里不留业务逻辑。
 */
class FocusStatsViewModel(service: FocusService) : ViewModel() {

    val records: StateFlow<List<FocusRecord>> = service.records
}
