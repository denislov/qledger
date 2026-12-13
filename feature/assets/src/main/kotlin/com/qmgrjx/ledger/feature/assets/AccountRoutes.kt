package com.qmgrjx.ledger.feature.assets

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument

private const val ACCOUNT_SCOPE_ARGS = "?ledgerId={ledgerId}&startDay={startDay}&endDay={endDay}"
private const val ROUTE_ACCOUNT_DETAIL = "account/{accountId}$ACCOUNT_SCOPE_ARGS"
private const val ROUTE_ACCOUNT_STATISTICS = "account/{accountId}/statistics$ACCOUNT_SCOPE_ARGS"
private const val ROUTE_ACCOUNT_EDITOR = "account/{accountId}/edit?scopeId={scopeId}"
private const val ROUTE_LOAN_PLAN = "account/{accountId}/loan-plan"

fun accountEditorRoute(id: Long, scopeId: Long?): String = "account/$id/edit?scopeId=${scopeId ?: 0L}"

private fun accountRouteArguments() = listOf(
    navArgument("accountId") { type = NavType.LongType },
    navArgument("ledgerId") {
        type = NavType.LongType
        defaultValue = 0L
    },
    navArgument("startDay") {
        type = NavType.LongType
        defaultValue = NO_ACCOUNT_DATE
    },
    navArgument("endDay") {
        type = NavType.LongType
        defaultValue = NO_ACCOUNT_DATE
    },
)

internal fun scopedAccountRoute(path: String, selection: AccountActivitySelection): String =
    "$path?ledgerId=${selection.ledgerId ?: 0L}" +
        "&startDay=${selection.dates?.start?.toEpochDay() ?: NO_ACCOUNT_DATE}" +
        "&endDay=${selection.dates?.end?.toEpochDay() ?: NO_ACCOUNT_DATE}"

fun NavGraphBuilder.accountRoutes(
    navController: NavHostController,
    openEditorFor: (Long) -> Unit,
    editTransaction: (Long) -> Unit,
    detailEnter: () -> EnterTransition,
    detailExit: () -> ExitTransition,
    detailPopEnter: () -> EnterTransition,
    detailPopExit: () -> ExitTransition,
) {
    composable(
        route = ROUTE_ACCOUNT_DETAIL,
        arguments = accountRouteArguments(),
        enterTransition = { detailEnter() },
        exitTransition = { detailExit() },
        popEnterTransition = { detailPopEnter() },
        popExitTransition = { detailPopExit() },
    ) {
        AccountLedgerScreen(
            onBack = { navController.popBackStack() },
            onEditTransaction = editTransaction,
            onEditAccount = { accountId -> navController.navigate(accountEditorRoute(accountId, null)) },
            onOpenLoanPlan = { accountId -> navController.navigate("account/$accountId/loan-plan") },
            onOpenStatistics = { accountId, selection ->
                navController.navigate(scopedAccountRoute("account/$accountId/statistics", selection))
            },
            onAddTransaction = openEditorFor,
        )
    }
    composable(
        route = ROUTE_ACCOUNT_EDITOR,
        arguments = listOf(
            navArgument("accountId") { type = NavType.LongType },
            navArgument("scopeId") {
                type = NavType.LongType
                defaultValue = 0L
            },
        ),
        enterTransition = { detailEnter() },
        exitTransition = { detailExit() },
        popEnterTransition = { detailPopEnter() },
        popExitTransition = { detailPopExit() },
    ) {
        AccountEditorScreen(onBack = { navController.popBackStack() })
    }
    composable(
        route = ROUTE_LOAN_PLAN,
        arguments = listOf(navArgument("accountId") { type = NavType.LongType }),
        enterTransition = { detailEnter() },
        exitTransition = { detailExit() },
        popEnterTransition = { detailPopEnter() },
        popExitTransition = { detailPopExit() },
    ) {
        LoanPlanScreen(
            onBack = { navController.popBackStack() },
            onOpenTransaction = editTransaction,
        )
    }
    composable(
        route = ROUTE_ACCOUNT_STATISTICS,
        arguments = accountRouteArguments(),
        enterTransition = { detailEnter() },
        exitTransition = { detailExit() },
        popEnterTransition = { detailPopEnter() },
        popExitTransition = { detailPopExit() },
    ) {
        AccountStatisticsScreen(
            onBack = { navController.popBackStack() },
            onOpenLedger = { accountId, selection ->
                navController.navigate(scopedAccountRoute("account/$accountId", selection))
            },
        )
    }
}
