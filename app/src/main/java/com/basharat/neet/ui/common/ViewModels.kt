package com.basharat.neet.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.basharat.neet.AppGraph
import com.basharat.neet.ui.syllabus.SyllabusViewModel
import com.basharat.neet.ui.today.TodayViewModel

/** Activity-scoped ViewModels (one MochiNavHost, no per-route stores). */
@Composable
fun todayViewModel(): TodayViewModel {
    val graph = AppGraph.get(LocalContext.current)
    return viewModel(factory = viewModelFactory { initializer { TodayViewModel(graph) } })
}

@Composable
fun syllabusViewModel(): SyllabusViewModel {
    val graph = AppGraph.get(LocalContext.current)
    return viewModel(factory = viewModelFactory { initializer { SyllabusViewModel(graph) } })
}
