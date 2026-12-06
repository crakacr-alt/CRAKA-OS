# PR #25 Windows test audit

The original Windows app JVM run at `78445b5` ran 605 tests with 26 failures and 34 skips. A separate clean checkout of the parent `a52db1a` ran 600 tests with the same 26 failures and 34 skips. Preview #67 passed the full Linux JVM and OWL suites, native sanitizers, APK update preflight, FOSS Debug build and both debug lints. Release #25 passed the minified unsigned FOSS assembly, release lints and artifact inspection.

| Count | Tests | Root cause and correction |
| --- | --- | --- |
| 6 | `AgentsTest`: `updatesRunHermesOnlyWhereItIsInstalled`, `newAgentsReceiveThePromptLiterally`, `aPromptStartingWithADashIsNoOption`, `copilotReceivesAnInteractivePromptAsOneLiteralArgument`, `pruneDeletesPrunableVersionsItself`. `SystemUpdatesTest.checkClearsALockNoPacmanHolds`. | Process creation failed before the shell could run because `sh` was absent from the Windows test process PATH. Full Linux jobs supply the shell. |
| 9 | `GpuTest.retiresOnlyOurOldMaliManifest`. `GuestFsTest`: `linksThemselvesStayUsable`, `neverLeavesTheGuest`, `loopsFail`, `readsWhatTheGuestSees`. `PhoneFoldersTest`: `aBrokenLinkOrPipeAtTheDestinationGoes`, `aLinkAtTheDestinationGoesAndItsTargetStays`, `onlyRealFilesAndFoldersCopyOut`. `ThemeDirsTest.symlinksAreSkipped`. | Windows rejected symlink creation in fixture setup. These exercise real link semantics and remain in Linux CI. |
| 1 | `EditorTextTest.binaryAndBigFilesAreLeftToMicro`. | Windows reserves `NUL` as a device name. The fixture uses an ordinary filename containing the same binary data. |
| 6 | `ManagedFilesTest`: `alwaysRewritesOwnedFiles`, `removesDroppedFilesUnlessEdited`, `updatesUneditedDefaults`, `aFailedWriteRemovesNothingAndRetries`. `VersionedTest.journalRecordsSteps`, `SecretsTest.keptWhenItCantBeRead`. | The Java `File.renameTo` path could not replace an existing target on this Windows filesystem. Secret recovery uses the same shared writer. The writer now fsyncs a unique sibling temporary file and uses NIO atomic replacement. |
| 4 | `ExamplesTest`: `phoneKeypadPastesANumber`, `readmeSamplesCompile`, `readmeExamplesExist`, `docsAreIndexed`. | Literal LF matching on a CRLF checkout missed the phone handler, code fences and section headings. The test reader normalizes line endings before applying the same assertions. |

[Original Preview](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47624560815) · [Original release validation](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47624560830)

The Windows rerun after the writer and fixture fixes ran 609 tests with 15 failures and 34 skips. All remaining failures are the shell and symlink cases in the table. The focused run of the affected suites passed all 57 tests.

A separate Windows rerun with Git for Windows sh on PATH reached the shell in all six cases. Six of eight selected tests still failed in the Windows process boundary, including literal argument and quote handling. The Linux workflow remains the reference for Android guest shell semantics.
