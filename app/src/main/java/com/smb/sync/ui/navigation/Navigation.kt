package com.smb.sync.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.smb.sync.ui.credentials.CredentialsScreen
import com.smb.sync.ui.editor.TaskEditorScreen
import com.smb.sync.ui.run.RunScreen
import com.smb.sync.ui.tasklist.TaskListScreen

/**
 * Navigation routes for the app.
 */
sealed class Screen(val route: String) {
    object TaskList : Screen("task_list")
    object TaskEditor : Screen("task_editor/{taskId}") {
        fun createRoute(taskId: Long?) = "task_editor/${taskId ?: -1}"
    }
    object Run : Screen("run/{taskId}") {
        fun createRoute(taskId: Long) = "run/$taskId"
        const val ARG_RUN_ALL = -999L
        fun createRunAllRoute() = "run/$ARG_RUN_ALL"
    }
    object Credentials : Screen("credentials")
}

@Composable
fun SmbSyncNavHost(
    navController: NavHostController = rememberNavController(),
    startDestination: String = Screen.TaskList.route
) {
    NavHost(
        navController = navController,
        startDestination = startDestination
    ) {
        composable(Screen.TaskList.route) {
            TaskListScreen(
                onNavigateToEditor = { taskId ->
                    navController.navigate(Screen.TaskEditor.createRoute(taskId))
                },
                onNavigateToRun = { taskId ->
                    navController.navigate(Screen.Run.createRoute(taskId))
                },
                onNavigateToRunAll = {
                    navController.navigate(Screen.Run.createRunAllRoute())
                },
                onNavigateToCredentials = {
                    navController.navigate(Screen.Credentials.route)
                }
            )
        }

        composable(
            route = Screen.TaskEditor.route,
            arguments = listOf(
                navArgument("taskId") {
                    type = NavType.LongType
                    defaultValue = -1L
                }
            )
        ) { backStackEntry ->
            val taskId = backStackEntry.arguments?.getLong("taskId") ?: -1L
            TaskEditorScreen(
                taskId = if (taskId == -1L) null else taskId,
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }

        composable(
            route = Screen.Run.route,
            arguments = listOf(
                navArgument("taskId") {
                    type = NavType.LongType
                }
            )
        ) { backStackEntry ->
            val taskId = backStackEntry.arguments?.getLong("taskId") ?: -1L
            RunScreen(
                taskId = taskId,
                runAll = taskId == Screen.Run.ARG_RUN_ALL,
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }
        
        composable(Screen.Credentials.route) {
            CredentialsScreen(
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }
    }
}
