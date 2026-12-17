package com.privapp.personel.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

@Composable
fun AppNav() {
    val nav = rememberNavController()
    val back: () -> Unit = { nav.popBackStack() }
    NavHost(navController = nav, startDestination = "liste") {
        composable("liste") {
            ListScreen(
                onOpen = { nav.navigate("personel/$it") },
                onAdd = { nav.navigate("personel/0") },
                onSettings = { nav.navigate("ayarlar") },
            )
        }
        composable("personel/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
            PersonScreen(onBack = back)
        }
        composable("ayarlar") {
            SettingsScreen(
                onBack = back,
                onSql = { nav.navigate("ayarlar/sql") },
                onDrive = { nav.navigate("ayarlar/drive") },
                onFields = { nav.navigate("ayarlar/kutular") },
                onRules = { nav.navigate("ayarlar/kurallar") },
            )
        }
        composable("ayarlar/sql") { SqlSettingsScreen(onBack = back) }
        composable("ayarlar/drive") { DriveSettingsScreen(onBack = back) }
        composable("ayarlar/kutular") { FieldsScreen(onBack = back) }
        composable("ayarlar/kurallar") { RulesScreen(onBack = back) }
    }
}
