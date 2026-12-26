package com.trader.salesmanager.ui.settings.backup

sealed class BackupException : Exception() {
    data class NewerBackupVersion(val found: Int) : BackupException()
    data class UnsupportedBackupVersion(val found: Int) : BackupException()
    data object Corrupted : BackupException()
    data object WrongPasswordOrCorrupted : BackupException()
    data object PasswordRequired : BackupException()
    data object EmptyBackup : BackupException()
    data object InvalidFile : BackupException()
    data object StorageFailed : BackupException()
    data object TooLarge : BackupException()
    data object ReadFailed : BackupException()
}
