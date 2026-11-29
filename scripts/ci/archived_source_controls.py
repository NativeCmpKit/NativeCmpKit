# SPDX-License-Identifier: Apache-2.0
"""Run byte-bound historical controls against the source revision they certify."""
import ast
from contextlib import contextmanager
from functools import wraps
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tarfile
from tempfile import TemporaryDirectory
from textwrap import indent
import unittest


ROOT = Path(__file__).resolve().parents[2]
PROTECTED = "scripts/ci/test_javafx_ordinary_success_trace.py"
PRE_MIGRATION_SOURCE = "d968257ff8dd3340f6b4cda2f1b890044679635f"
SHARE_COMPOSITION_SOURCE = "086224e97cf74c1cc30277b4c6b321867de725df"
CAMERA_TOOLING562_SOURCE = "30db3ed785e13013b5de3939fdd6eb70b6d4b25a"
ARCHIVE_CONTROL_EVIDENCE = {
    CAMERA_TOOLING562_SOURCE: (
        "docs/development/evidence/current-platform-recovery-20261101/camera-home-baseline556-559/final-inputs.json",
    ),
}
EXCLUSIONS = (
    f":(exclude){PROTECTED}",
    ":(exclude)AGENTS.md",
    ":(exclude,glob)docs/**/evidence/**",
    ":(exclude,glob)docs/**/upstream-snapshots/**",
)

HISTORICAL_MODULES = {
    # These fixture cases validate exact historical source images. Current
    # admission tests use the migrated paths and source pins separately.
    "test_android_camera_callback_owner_unit_isolation742": (
        "ee879e2cb529d2f75a6eadb8ac0156e5808321ba", "AndroidCameraCallbackOwnerUnitIsolation742Controls", 1, 120),
    "test_android_camera_owned_avd_console_name": (
        "34a533b93599b00a15d80b4445ce332335a98c60", "OwnedAvdConsoleNameNewOnlyTests", 9, 120),
    "test_android_camera205_owning_admission": (
        PRE_MIGRATION_SOURCE, "Camera205OwningAdmissionNewOnlyTests", 6, 120),
    "test_android_camera_pre_reporter_fail_fast": (
        "0c7a909e734ec34f2d305b13270a8dfaed03b74e", "PreReporterFailFastNewOnlyTests", 18, 1000),
    "test_android_camera_scalar_control_refusal": (
        "23e0ed9bc68c78b7c1e2549c1518a86d172e4b8c", "ScalarControlRefusalNewOnlyTests", 12, 120),
    "test_android_camera_settings_activity_reference_prefix_diagnostics": (
        "ee879e2cb529d2f75a6eadb8ac0156e5808321ba", "CameraActivityReferencePrefixDiagnosticsNewOnlyTests", 9, 120),
    "test_android_camera_startup_readiness": (
        "34a533b93599b00a15d80b4445ce332335a98c60", "CameraStartupReadinessNewOnlyTests", 18, 120),
    "test_android_external328_source_projection": (
        "ee879e2cb529d2f75a6eadb8ac0156e5808321ba", "External328SourceHistoryControls", 13, 180),
    "test_android_external337_fixture_recovery": (
        "dd614a75bba7dda1678f7a0cfcf97943697db92f", "External337FixtureRecoveryControls", 6, 120),
    "test_android_io_named_system_resource_qualification": (
        PRE_MIGRATION_SOURCE, "NamedSystemFixedCandidateQualificationControls", 22, 90),
    "test_android_io_named_system_resource_refusal": (
        PRE_MIGRATION_SOURCE, "NamedSystemResourceRefusalControls", 13, 90),
    "test_android_permission_demo_denial_absence": (
        PRE_MIGRATION_SOURCE, "AndroidPermissionDemoDenialAbsenceSourceGuards", 10, 120),
    "test_android_permission_demo_timeout_review": (
        PRE_MIGRATION_SOURCE, "AndroidPermissionDemoTimeoutReviewTests", 8, 120),
    "test_android_permission_lifecycle_fixture_admission": (
        "4cc34cf2e0a58eef50c583a24a157b1f2487be59", "AndroidPermissionLifecycleFixtureAdmissionTests", 9, 180),
    "test_apple_image_launcher_source_projection": (
        "ee879e2cb529d2f75a6eadb8ac0156e5808321ba", "ImageLauncherSourceProjectionControls", 12, 120),
    "test_arm64_stop_candidate_source_projection": (
        "c5bc917a5e56d0249383ae2e3e8f0cd65b60ba58", "Arm64StopHistoryTests", 6, 120),
    "test_camera_ci213_source_projection": (
        "34a533b93599b00a15d80b4445ce332335a98c60", "CameraCI213ProjectionTests", 5, 120),
    "test_camera_handoff_fixture_recovery": (
        "7c94640aade97d8afc35b595e3109e9fe7619682", "CameraHandoffFixtureRecoveryControls", 4, 120),
    "test_camera_home571_fixture_recovery": (
        PRE_MIGRATION_SOURCE, "Home571FixtureRecoveryControls", 4, 120),
    "test_camera_home_affinity_source_projection": (
        PRE_MIGRATION_SOURCE, "HomeAffinitySourceProjectionControls", 6, 120),
    "test_camera_home_baseline_source_projection": (
        "ecb6559dfd8a76f438fdcc034c99b8a8f49fd422", "HomeBaselineHistoryTests", 8, 120),
    "test_camera_producer698_fixture_recovery": (
        "2ee751a203f488249839873bfe6590edd73b65ea", "CameraProducer698FixtureRecoveryControls", 6, 120),
    "test_camera_recents_fixture_recovery": (
        "7c94640aade97d8afc35b595e3109e9fe7619682", "CameraRecentsFixtureRecoveryControls", 4, 120),
    "test_camera_tooling562_source_projection": (CAMERA_TOOLING562_SOURCE, "CameraTooling562Controls", 6, 120),
    "test_camera_tooling566_source_projection": (
        "4ae49b6e23d13dac4d4da3c869ebb53ba86212c8", "CameraTooling566Controls", 8, 120),
    "test_calendar_share_selector_source_projection": (
        "ee879e2cb529d2f75a6eadb8ac0156e5808321ba", "CalendarShareSelectorSourceControls", 6, 120),
    "test_ci224_shared_source_composition": (
        "c21a4c59d46aa1ef935e80af88227626c8a54e37", "CI224SharedSourceCompositionTests", 5, 150),
    "test_ci245_terminal_source_bridge": (
        "34a533b93599b00a15d80b4445ce332335a98c60", "CI245TerminalBridgeControls", 6, 120),
    "test_ci668_outer_source_projection": (
        "ee879e2cb529d2f75a6eadb8ac0156e5808321ba", "Ci668OuterIngressTests", 8, 180),
    "test_ci_source_domain740": (
        PRE_MIGRATION_SOURCE, "CiSourceDomain740R2Controls", 10, 120),
    "test_desktop_policy_creation_recovery": (
        "e88434bc35df2f76393fdb488656dda0179acc4f", "DesktopPolicyCreationRecoveryControls", 13, 120),
    "test_desktop_policy_history_readers": (
        "635202b7336429b821ef85e9261f42f5838a6a23", "DesktopPolicyHistoryReaderControls", 2, 120),
    "test_desktop_tls_finished_write_recovery": (
        "e88434bc35df2f76393fdb488656dda0179acc4f", "DesktopTlsFinishedWriteRecoveryModels", 8, 120),
    "test_desktop_windows_tls_recovery": (
        "c5bc917a5e56d0249383ae2e3e8f0cd65b60ba58", "DesktopWindowsTlsRecoveryControls", 8, 120),
    "test_foojay_six_owner_settings_history742": (
        "ee879e2cb529d2f75a6eadb8ac0156e5808321ba", "FoojaySixOwnerSettingsHistoryControls", 4, 120),
    "test_ios_geometry_simulator_source_projection": (
        "f566078507bbfc000244561ed925565913c3342b", "OwnedGeometrySourceControls", 8, 120),
    "test_ios_modal_fixture_reader_recovery": (
        "5e0dc71311035d074725fdd1e67f0ea1756de12b", "ModalFixtureReaderRecoveryControls", 3, 120),
    "test_ios_modal_shared_fixture_recovery": (
        PRE_MIGRATION_SOURCE, "SharedModalFixtureRecoveryControls", 2, 120),
    "test_ios_owned_geometry_fixture_recovery": (
        PRE_MIGRATION_SOURCE, "SharedGeometryFixtureRecoveryControls", 4, 120),
    "test_ios_owned_geometry_mirror_recovery": (
        PRE_MIGRATION_SOURCE, "OwnedGeometryMirrorRecoveryControls", 2, 120),
    "test_ios_popover_history_composition": (
        PRE_MIGRATION_SOURCE, "PopoverWorkerHistoryCompositionControls", 5, 120),
    "test_ios_popover_worker_fixture_recovery": (
        PRE_MIGRATION_SOURCE, "PopoverWorkerFixtureRecoveryControls", 4, 120),
    "test_ios_share_owned_root_barriers": (
        PRE_MIGRATION_SOURCE, "IosShareOwnedRootBarrierControls", 8, 120),
    "test_ios_share_terminal_failure_observation": (
        "c660de30f4ede3303dd4af27614082ed2bb5abd1", "IosShareTerminalFailureObservationNewOnlyTests", 8, 180),
    "test_ios_sheet_repeat_fixture_recovery": (
        PRE_MIGRATION_SOURCE, "SheetRepeatFixtureRecoveryControls", 3, 120),
    "test_ios_ui_related_source_projection": (
        "afc0a727f60a9278c96cf9721157ba7413229c10", "UiRelatedSourceProjectionControls", 11, 180),
    "test_macos_share_missing_source_projection": (
        "ecff7df2b46fd15fb67ec2c077c301da2799fe64", "MissingShare630SourceControls", 4, 120),
    "test_producer698_batch_source_fixture_recovery": (
        "2ee751a203f488249839873bfe6590edd73b65ea", "Producer698BatchSourceFixtureRecoveryControls", 8, 180),
    "test_producer698_shared_fixture_recovery676": (
        "2ee751a203f488249839873bfe6590edd73b65ea", "Producer698SharedFixtureRecoveryControls", 7, 180),
    "test_related_current_ingress620": (
        "4cc34cf2e0a58eef50c583a24a157b1f2487be59", "RelatedCurrentIngress620Controls", 6, 120),
    "test_share_clipboard_wasm_framework_recovery": (
        "5539c0085dd8e1f3af4302026556aaa7bdabef96", "ShareClipboardWasmFrameworkRecoveryTests", 12, 120),
    "test_share_clipboard_wasm_recovery": (
        "5539c0085dd8e1f3af4302026556aaa7bdabef96", "ShareClipboardWasmRecoveryTests", 17, 120),
    "test_share_clipboard_wasm_selection_diagnostic": (
        "5539c0085dd8e1f3af4302026556aaa7bdabef96", "ShareClipboardWasmSelectionDiagnosticTests", 4, 120),
    "test_terminal_awt240_source_projection": (
        "34a533b93599b00a15d80b4445ce332335a98c60", "TerminalAwt240SourceControls", 8, 180),
    "test_ui_alert_container_timeout_observation": (
        "2d0af6e92fe0aba099afb8a199ff9351cc6142c3", "AlertContainerTimeoutNewSourceControls", 6, 120),
    "test_ui_alert_important_recovery": (
        "2d0af6e92fe0aba099afb8a199ff9351cc6142c3", "AlertImportantRecoveryNewOnlyTests", 19, 120),
    "test_webview_current_contract667_source_projection": (
        "044d9aa83ad19fa77ddf94f36a7700f3b52de4b1", "WebViewCurrentContract667Controls", 6, 120),
}

HISTORICAL_CLASSES = {
    "test_android_camera_developer_prerequisite": (
        ("ee879e2cb529d2f75a6eadb8ac0156e5808321ba", "ControllerOwnershipModels", 8, 120),
    ),
    "test_android_camera_settings_activity_boundary": (
        ("e16268a68e6582a4cceeed3c18335789d99646d0", "ActivityBoundarySourceGuard", 2, 120),
    ),
    "test_android_webview_request_selector": (
        (PRE_MIGRATION_SOURCE, "AndroidHeldStartDiagnosticGuardControls", 13, 120),
    ),
    "test_camera_recents_observation": (
        (PRE_MIGRATION_SOURCE, "CameraRecentsSourceControls", 4, 120),
        (PRE_MIGRATION_SOURCE, "CameraRecentsHistoricalCompositionControls", 3, 120),
    ),
    "test_macos_share_ci668_composition": (
        (SHARE_COMPOSITION_SOURCE, "ShareCi668CompositionTests", 24, 180),
        (SHARE_COMPOSITION_SOURCE, "CookieShareCi668JointSuccessor607Tests", 7, 180),
        (SHARE_COMPOSITION_SOURCE, "CookieShareProducerSourceSuccessor2eeTests", 5, 180),
        (SHARE_COMPOSITION_SOURCE, "CookieShareBudget707SourceSuccessorTests", 4, 180),
        ("626eba139830661cffe777301f83b923128fd5b7", "CookieShareFailure711SourceSuccessorTests", 6, 180),
    ),
}

HISTORICAL_METHODS = {module: (binding,) for module, binding in {
    "test_android_camera_boot_busy": (
        "ee879e2cb529d2f75a6eadb8ac0156e5808321ba", "CameraBootBusyControls", (
            "test_exact_additive_history_roundtrip_refuses_old_drift_and_linked_manifest",
            "test_old_classifier_parser_controller_and_native_inputs_remain_unchanged",
        ),
    ),
    "test_android_camera_boot_handoff": (
        "7c94640aade97d8afc35b595e3109e9fe7619682", "CameraBootHandoffControls", (
            "test_new_stage_exact_inverse_preserves_old_pins_sources_and_roundtrip",
            "test_new_stage_history_refuses_mutated_old_partial_and_wrong_type_current_bytes",
            "test_changed_controller_keeps_capture_compile_revalidation_and_native_order",
        ),
    ),
    "test_android_camera_documented_data_default": (
        "e16268a68e6582a4cceeed3c18335789d99646d0", "DocumentedDataDefaultTests", (
            "test_only_new_branch_is_exact_pair_and_fixed_launch_has_no_userdata_overrides",
        ),
    ),
    "test_android_camera_live_task_refusal_observation": (
        PRE_MIGRATION_SOURCE, "LiveLeafSourceScopeControls", (
            "test_dispatch_leaf_is_unlisted_by_all_existing_source_bindings_and_original_actions_are_unchanged",
        ),
    ),
    "test_android_camera_settings_activity_refusal_diagnostics": (
        "ee879e2cb529d2f75a6eadb8ac0156e5808321ba", "SettingsActivityObservationInverseTest", (
            "test_exact_four_fragment_inverse_retains_entire_historical_source_and_refuses_mutations",
        ),
    ),
    "test_android_io_named_button_rendering": (
        PRE_MIGRATION_SOURCE, "NamedSystemButtonRenderingControls", (
            "test_exact_four_deltas_roundtrip_retains_original_observers_actions_and_source",
            "test_historical_resource_and_detail_bridges_return_exact_current_and_old_hashes",
        ),
    ),
    "test_android_io_named_gate_details": (
        PRE_MIGRATION_SOURCE, "NamedSystemIoGateDetailImportantControls", (
            "test_exact_derivative_inverse_retains_authored_observer_and_original_native_bytes",
        ),
    ),
    "test_android_io_named_system_documents_gate_observation_placement": (
        PRE_MIGRATION_SOURCE, "NamedSystemIoGateObservationPlacementNewControl", (
            "test_new_relocated_row_closing_cannot_label_toolbar_timeout_as_owned_row",
        ),
    ),
    "test_android_io_named_system_documents_gate_observations": (
        PRE_MIGRATION_SOURCE, "NamedSystemIoGateObservationNewControls", (
            "test_new_complete_inverse_preserves_original_and_cannot_certify_native",
            "test_new_direct_historical_resource_bridge_retains_original154_hash_without_old_test_replay",
        ),
    ),
    "test_android_io_named_system_resource_admission": (
        PRE_MIGRATION_SOURCE, "NamedSystemResourceAdmissionControls", (
            "test_original_native_selectors_callback_grants_IO_and_cleanup_are_exact_bytes",
            "test_historical22_reconstruction_retains_original_canonical_hash_and_mutations",
            "test_current_manifest_history_requires_exact_remote_union_and_rejects_prior_or_drift",
        ),
    ),
    "test_android_permission_demo_selector": (
        PRE_MIGRATION_SOURCE, "AndroidPermissionDemoSelectorGuards", (
            "test_removing_only_selection_metadata_restores_every_original_source_byte",
        ),
    ),
    "test_android_webview_request_selector": (
        PRE_MIGRATION_SOURCE, "AndroidWebViewRequestSelectorModels", (
            "test_compiled_projection_keeps_exact_diagnostic_hash_and_refuses_partial_metadata_or_body_changes",
            "test_stripping_only_selection_metadata_preserves_both_original_bodies_and_exact_diagnostic_helpers",
        ),
    ),
    "test_android_webview_request_state": (
        PRE_MIGRATION_SOURCE, "AndroidWebViewRequestStateGuards", (
            "test_full_source_manual_reset_is_refused_before_separate_helper_projection",
            "test_normal_native_source_has_exact_forwarded_owned_start_error_loading_reload_dom_and_cleanup_witnesses",
            "test_public_stop_actual302_and_final_url_reload_require_real_forwarded_eof_metadata_owner_and_dom_witnesses",
            "test_separate_stop_redirect_source_preserves_compiled_method_and_exact_reviewed_diagnostic_projection",
            "test_stop_redirect_source_models_reject_host_disconnect_fake302_raw_stop_or_metadata_and_cleanup_shortcuts",
        ),
    ),
    "test_android_webview_stop_redirect_recovery": (
        PRE_MIGRATION_SOURCE, "AndroidWebViewStopRedirectRecoveryControls", (
            "test_four_seed_expectations_and_exact_original_inverse_preserve_all_helpers_and_accepted_body",
            "test_inverse_barrier_refuses_old_partial_duplicate_unknown_native_changes",
            "test_retained_native_witnesses_refuse_eof302_reload_or_cleanup_shortcuts",
        ),
    ),
    "test_desktop_webview_stop_windows_recovery": (
        PRE_MIGRATION_SOURCE, "DesktopWebViewStopWindowsRecoveryTests", (
            "test_failure_resource_capture_is_one_post_refusal_guarded_call_with_original_fixture_bytes_preserved",
            "test_sole_fixture_insertion_accepted_bodies_production_and_evidence_pipeline_are_unchanged",
        ),
    ),
    "test_desktop_webview_stop_failure_frames": (
        "c660de30f4ede3303dd4af27614082ed2bb5abd1", "DesktopWebViewStopFailureFramesSourceTest", (
            "test_new_frame_extension_inverse_preserves_original_stop_fixture_and_resource_body",
        ),
    ),
    "test_ci_fixture_successor730": (
        "0c7a909e734ec34f2d305b13270a8dfaed03b74e", "CiFixtureSuccessor730Controls", (
            "test_new01_exact_six_fixtures_and_owning_routing_control_roundtrips_keep_old_guards",
            "test_new02_raw301_current303_and_exact_copied_dependencies_remain_distinct",
            "test_new03_schema_alias_size_and_changed_copied_dependency_refuse_with_owned_cleanup",
            "test_new04_exact_capacity734_raw_pin_and_two_copied_inputs_preserve_r1_nine_routes_without_enrollment",
        ),
    ),
    "test_ci_source_recovery740_742": (
        PRE_MIGRATION_SOURCE, "CentralSourceRecovery740742Controls", (
            "test01_outer_complete_roundtrips_reject_old_drift_types_and_unlisted_enrollment",
            "test02_fresh_actual303_hashes_and_named175_190_40_36_remain_distinct",
            "test03_separate_model_dependencies_are_fresh_ordinary_and_removed_without303_enrollment",
            "test04_finite_manifest_original_authority_fragments_and_aliases_refuse",
            "test06_real_library_snapshot_doc_membership_drift_custody_and_absence_behavior",
            "test07_real_latest_android_raw_qualifies_core_once_before_the_unchanged_inverse",
            "test08_android_history_is_after_only_and_preserves_old_unknown_and_excluded_data",
        ),
    ),
    "test_ci_source_domain740_inverse_memo743": (
        PRE_MIGRATION_SOURCE, "CiSourceDomain740InverseMemo743Controls", (
            "test08_warm_inverse_retains_fresh_real_document_binding_filesystem_and_root_checks",
        ),
    ),
    "test_calendar_appkit_content_boundary740": (
        PRE_MIGRATION_SOURCE, "CalendarAppKitContentBoundary740Controls", (
            "test01_exact_cases_only_boundary_preserves_original_pins_and_ordinary_custody",
        ),
    ),
    "test_external328_337_failed_ingress730": (
        PRE_MIGRATION_SOURCE, "External328337FailedIngress730Controls", (
            "test02_actual_native_manifest_is_held_and_only_immutable_io_data_inverse_matches_old328_pin",
            "test03_controller_outer_raw_then_exact_android_then_old328_data_keeps_unknown_refusals",
        ),
    ),
    "test_offline_tooling_failure_evidence711": (
        "626eba139830661cffe777301f83b923128fd5b7", "FailureProgress711Controls", (
            "test_exact_two_fragment_delta_preserves_primary_cleanup_eligibility_and_all_other_source",
            "test_only_failure_buffer_wiring_keeps_inventory_first_and_adds_no_heartbeat_or_child_read",
        ),
    ),
    "test_offline_tooling_failure_inventory": (
        PRE_MIGRATION_SOURCE, "NewFailureInventoryControls", (
            "test_repository_controls_need_only_sibling_source_not_external_proposal",
            "test_single_fragment_keeps_all_other_owner_ast_and_tail_exact",
        ),
    ),
    "test_offline_tooling_failure_parent_ids658": (
        PRE_MIGRATION_SOURCE, "FailureParentIds658Controls", (
            "test_exact_one_fragment_inverse_preserves_all_old_functions_and_top_level_source",
            "test_one_buffer_only_hook_preserves_711_endpoints_and_adds_no_reads_or_budget_change",
        ),
    ),
    "test_share_settings_fixture_recovery": (
        PRE_MIGRATION_SOURCE, "ShareSettingsFixtureRecoveryTests", (
            "test_support_inverse_admits_only_the_exact_owning_repair_and_rejects_drift",
        ),
    ),
    "test_ios_modal_lifecycle_replacement": (
        PRE_MIGRATION_SOURCE, "IosModalLifecycleReplacementTests", (
            "test_history_restores_every_routing_byte_without_refreshing_original_modal_pins",
        ),
    ),
    "test_ios_modal_ownership_batch": (
        PRE_MIGRATION_SOURCE, "IosModalOwnershipBatchTests", (
            "test_current_modal_sources_restore_exact_history_without_admitting_old_or_mutated_sources",
        ),
    ),
    "test_ios_modal_worker_startup": (
        PRE_MIGRATION_SOURCE, "ModalWorkerStartupControls", (
            "test_exact_owning_inverse_restores_all_old_pins_and_refuses_historical_or_mutated_current_sources",
            "test_worker_pool_is_call_owned_without_changing_main_dispatch_or_any_original_lifecycle_body",
        ),
    ),
    "test_ios_modal_xcui_batch": (
        PRE_MIGRATION_SOURCE, "IosModalXcuiBatchControls", (
            "test_exact_six_path_history_restores_prior_bytes_preserves_old_pins_and_refuses_tampering",
        ),
    ),
    "test_ios_popover_bar_recovery": (
        PRE_MIGRATION_SOURCE, "PopoverBarRecoveryControls", (
            "test_ancestor_peeling_is_nonrecursive_and_latest_partial_foreign_or_historical_refuse",
            "test_exact_new_fragments_roundtrip_keep_all_four_accepted_method_bodies_and_old_pins",
        ),
    ),
    "test_ios_popover_geometry": (
        PRE_MIGRATION_SOURCE, "PopoverGeometryControls", (
            "test_ancestor_projection_reuses_old_pins_without_replaying_native",
            "test_exact_fragment_roundtrip_preserves_every_existing_input_preimage",
            "test_historical_partial_foreign_sources_never_admit_as_current",
        ),
    ),
    "test_ios_sheet_cancellation_repeat": (
        PRE_MIGRATION_SOURCE, "SheetCancellationRepeatControls", (
            "test_seven_exact_additive_fragments_preserve_every_old_worker_pin_and_refuse_mutation",
        ),
    ),
    "test_ios_worker_completion": (
        "afcc8076dd175e36a221b09b446f4213bc4c6bd1", "WorkerCompletionControls", (
            "test_exact_additive_history_preserves_all_old_pins_without_recursive_readmission",
        ),
    ),
    "test_ios_webview_lifecycle_focus": (
        PRE_MIGRATION_SOURCE, "IosWebViewLifecycleFocusTests", (
            "test_host_preserves_the_accepted_worker_native_identity_and_every_cleanup_statement",
        ),
    ),
    "test_ios_xcui_foreground_recovery": (
        "ac5e1c4eea203ff521c01438151dd2da61db9ca7", "XcuiForegroundRecoveryControls", (
            "test_current_two_path_inverse_is_exact_and_old_worker_six23_pins_remain_immutable",
        ),
    ),
    "test_ios_xctest_project_root_recovery": (
        PRE_MIGRATION_SOURCE, "XCTestProjectRootRecoveryControls", (
            "test_additive_one_line_inverse_keeps_the_six23_original_bindings_and_current_admission_strict",
        ),
    ),
    "test_macos_share_missing_ci": (
        "ecff7df2b46fd15fb67ec2c077c301da2799fe64", "MissingShare630CiControls", (
            "test_workflow_keeps_jni_independent_and_only_adds_two_json_xml_artifact_globs",
        ),
    ),
    "test_native_matrix_share_missing_aliases": (
        PRE_MIGRATION_SOURCE, "NativeMatrixShareMissingAliasTests", (
            "test_exact_historical_matrix_without_new_alias_never_reads_new_controller",
        ),
    ),
    "test_share_ci_pure_json_content676": (
        "4cc34cf2e0a58eef50c583a24a157b1f2487be59", "ShareCIPureJSONContent676Controls", (
            "test07_warm_manifest_and_every_predecessor_drift_refuse_and_direct_mutable_schema_is_uncached",
            "test08_warm_portable_reads_close_only_owned_descriptors_and_do_not_hide_aliases",
            "test10_only_pure_content_is_memoized_and_direct_current_payload_checks_stay_live",
        ),
    ),
    "test_source_path_memoization714": (
        PRE_MIGRATION_SOURCE, "SourcePathMemoization714Tests", (
            "test10_actual_historical_projection_retains_exact_prior_result",
        ),
    ),
    "test_tooling656_fixture_recovery": (
        PRE_MIGRATION_SOURCE, "Tooling656FixtureRecoveryControls", (
            "test_one_complete_fixture_derivative_keeps_original_pin_and_refuses_stale_partial_and_type_drift",
            "test_latest_raw_admission_and_idempotent_recents_ancestor_are_distinct_domains",
            "test_ancestor_hooks_and_exact_image_operand_keep_every_original_method_and_assertion",
        ),
    ),
    "test_webview_appkit_unchanged_finite3_742": (
        PRE_MIGRATION_SOURCE, "WebViewAppKitUnchangedFinite3Controls", (
            "test_NEW_exact_three_current_history_original_pins_and_fourth_exclusion",
        ),
    ),
}.items()}

HISTORICAL_METHODS["test_ci_source_recovery740_742"] += (
    (PRE_MIGRATION_SOURCE, "CentralSourceRecovery740742Controls", (
        "test05_generic_exclusions_and_pure676_714_keep_actual_and_original_ast_bodies",
        "test09_exact_io_owning_import_placement_and_new_outer_binding_are_not303_enrollment",
    ), True),
)
HISTORICAL_METHODS["test_cookie_common_jdk_content_boundary740"] = (
    (PRE_MIGRATION_SOURCE, "CookieCommonJdkContentBoundary740Controls", (
        "test01_exact_common_jdk_content_current_history_and_own_guard_preserve_original_cookie_pins",
    ), True),
)
HISTORICAL_METHODS["test_webview_tooling656_successor742"] = (
    (PRE_MIGRATION_SOURCE, "WebViewTooling656Successor742Controls", (
        "test_NEW_exact_latest_tooling671_chain_restores_original656_and_preserves_appkit_history",
    ), True),
)

# Separate historical stages and classes share this discovery module.
HISTORICAL_METHODS["test_android_camera_callback_configure_once793"] = (
    (PRE_MIGRATION_SOURCE, "AndroidCameraCallbackConfigureOnce793Controls", (
        "test_NEW_private_bulk_documents_immutable_fresh_public_parity_and_full_custody",
        "test_NEW_strict_current_and_after_only_history_refuse_old_partial_displaced_and_unknown_helper",
    )),
    (PRE_MIGRATION_SOURCE, "CookieCI668OwnerRoute794Controls", (
        "test_NEW_cookie_CI_exact_current_route_preserves_all40_actual_source_digests",
        "test_NEW_cookie_CI_old_partial_unknown_refuse_current_history_is_after_only",
    )),
    ("ee879e2cb529d2f75a6eadb8ac0156e5808321ba", "CookieCI668OwnerRoute794Controls", (
        "test_NEW_cookie_current_own_template_and_original_inverse_prefixes_stay_exact",
    )),
)

HISTORICAL_METHODS["test_ci_fixture_successor730"] += (
    (PRE_MIGRATION_SOURCE, "CiFixtureSuccessor730Controls", (
        "test_new06_existing734_then_original711_620_and_inventory_guards_hold_without_owner_execution",
        "test_new09_failed10_six_rows_keep_strict_raw_old_refusal_and_sealed_copy_split",
        "test_new10_raw_ff_boundaries_qualify_once_then_existing_ancestor_data_refuses_old_and_drift",
        "test_new11_copied777_current_custody_refuses_prior_drift_missing_and_alias_in_owned_finite_copy",
        "test_new15_warm_serializer_and_helper_drift_use_original_uncached_behavior",
        "test_new17_warm_manifest_hash_missing_symlink_and_hardlink_refuse_before_cache",
    )),
    (PRE_MIGRATION_SOURCE, "CiRawOperation743R5Controls", (
        "test_new743_private_raw_rows_preserve_owner_root_documents_fresh_public_and_every_inverse_guard",
        "test_new743_remote_platform_operand_precedes_sealed_history_with_fresh_public_custody",
    )),
    (PRE_MIGRATION_SOURCE, "JsonScalarMaterialization743Tests", (
        "test_new08_original_filesystem_parser_shape_and_custody_guards_are_unchanged",
    )),
    (PRE_MIGRATION_SOURCE, "CiFixtureSuccessor730Controls", (
        "test_new05_ordinary_six_roundtrips_refuse_old_partial_foreign_and_preserve_original730_bytes",
        "test_new07_related_ten_roundtrips_strict_current_and_history_keep_copied777_out_of_raw301",
        "test_new08_related_previous_first_nine_and_original730_are_exact_data_not_reexecuted_source",
        "test_new12_ancestor_cache_hits_keep_fresh_ordinary_json_and_all34_bindings",
        "test_new14_warm_changed_parser_tree_still_faces_exact_ancestor_hash",
    ), True),
)


@contextmanager
def _source_snapshot(revision, root):
    if re.fullmatch(r"[0-9a-f]{40}", revision) is None:
        raise ValueError("A full historical commit is required")
    with TemporaryDirectory(prefix="nativecmpkit-historical-controls-") as name:
        folder = Path(name)
        archive = folder / "source.tar"
        with archive.open("xb") as output:
            subprocess.run(["git", "-C", str(root), "archive", "--format=tar", revision, "--", ".", *EXCLUSIONS],
                           stdout=output, check=True, timeout=45)
        checkout = folder / "checkout"
        checkout.mkdir()
        with tarfile.open(archive) as package:
            if any(member.name == PROTECTED or not (member.isfile() or member.isdir()) for member in package.getmembers()):
                raise ValueError("Historical source archive contains an inadmissible entry")
            package.extractall(checkout, filter="data")
        archive.unlink()
        for relative in ARCHIVE_CONTROL_EVIDENCE.get(revision, ()):
            payload = subprocess.check_output(["git", "-C", str(root), "show", f"{revision}:{relative}"], timeout=15)
            evidence = checkout / relative
            evidence.parent.mkdir(parents=True, exist_ok=True)
            with evidence.open("xb") as output:
                output.write(payload)
        (folder / "tmp").mkdir()
        yield checkout


def _environment(checkout):
    private_temp = str(checkout.parent / "tmp")
    return {**os.environ, "PYTHONPATH": str(checkout / "scripts/ci"), "PYTHONNOUSERSITE": "1",
            "TMPDIR": private_temp, "TMP": private_temp, "TEMP": private_temp}


# Keep the original module and class fixtures in one child. The result file is
# separate from the log so native-output-like strings cannot count as cases.
_RUN_ARCHIVED_CLASS = """
import json
from pathlib import Path
import sys
import unittest

class Result(unittest.TextTestResult):
    def __init__(self, *args):
        super().__init__(*args)
        self.successes = []

    def addSuccess(self, test):
        super().addSuccess(test)
        self.successes.append(test.id())

suite = unittest.defaultTestLoader.loadTestsFromName(sys.argv[1])
result = unittest.TextTestRunner(resultclass=Result, verbosity=2).run(suite)
Path(sys.argv[2]).write_text(json.dumps(result.successes), encoding="ascii")
sys.exit(0 if result.wasSuccessful() and result.testsRun == len(result.successes) else 1)
"""


def archived_module_suite(module, binding, loader, root=ROOT, *, whole_module=True):
    """Keep every original test identity and require a real pass from the snapshot."""
    revision, class_name, count, timeout = binding
    source = root / "scripts/ci" / f"{module}.py"
    if source.relative_to(root).as_posix() == PROTECTED:
        raise ValueError("Protected test suite cannot be archived")
    tree = ast.parse(source.read_bytes(), filename=str(source))
    classes = {}
    for owner in (node for node in tree.body if isinstance(node, ast.ClassDef)):
        methods = [node.name for node in owner.body
                   if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef))
                   and node.name.startswith(loader.testMethodPrefix)]
        if methods:
            classes[owner.name] = methods
    names = classes.get(class_name, ())
    if ((whole_module and set(classes) != {class_name})
            or len(names) != count or len(set(names)) != count):
        raise ValueError(f"Historical test population changed for {module}")
    qualified_class = f"{module}.{class_name}"
    expected = {f"{qualified_class}.{name}" for name in names}

    def setup(cls):
        with _source_snapshot(revision, root) as checkout:
            receipt = checkout.parent / "successful-tests.json"
            result = subprocess.run([sys.executable, "-B", "-c", _RUN_ARCHIVED_CLASS, qualified_class, str(receipt)],
                                    cwd=checkout, env=_environment(checkout), stdout=subprocess.PIPE,
                                    stderr=subprocess.STDOUT, text=True, timeout=timeout)
            if result.returncode != 0:
                raise AssertionError(f"Historical suite {qualified_class} at {revision} exited {result.returncode}\n"
                                     f"{indent(result.stdout[-12000:], '    ')}")
            successes = json.loads(receipt.read_text(encoding="ascii"))
            if type(successes) is not list or len(successes) != count or set(successes) != expected:
                raise AssertionError(f"Historical suite {qualified_class} did not execute its exact test population")
            cls.successes = frozenset(successes)

    def verify(self):
        self.assertIn(self.id(), self.successes)

    case = type(class_name, (unittest.TestCase,), {"__module__": module, "setUpClass": classmethod(setup),
                                                   **dict.fromkeys(names, verify)})
    return loader.loadTestsFromTestCase(case)


def replace_archived_class(module, binding, live, loader, root=ROOT):
    """Keep the live fixture groups and replace only the exact historical class."""
    archived = archived_module_suite(module, binding, loader, root, whole_module=False)
    candidates = list(live)
    expected = {case.id() for case in archived}
    matches = []
    for index, group in enumerate(candidates):
        if isinstance(group, unittest.TestSuite):
            cases = list(group)
            if (len(cases) == len(expected) and all(isinstance(case, unittest.TestCase) for case in cases)
                    and {case.id() for case in cases} == expected):
                matches.append(index)
    if len(matches) != 1:
        raise ValueError(f"Historical test class no longer matches one discovery group in {module}")
    candidates[matches[0]] = archived
    return loader.suiteClass(candidates)


def bind_archived_methods(module, bindings, suite):
    """Keep current cases and bind each historical case to its own source revision."""
    cases = (case for group in suite if isinstance(group, unittest.TestSuite) for case in group)
    owners = {type(case).__name__: type(case) for case in cases
              if isinstance(case, unittest.TestCase) and type(case).__module__ == module}
    seen = set()

    def bind(revision, class_name, methods, use_current_case=False):
        identities = {(class_name, name) for name in methods}
        if class_name not in owners or seen & identities:
            raise ValueError(f"Historical methods no longer match distinct discovery cases in {module}")
        archived_source_controls(revision, methods, timeout=120, use_current_case=use_current_case)(owners[class_name])
        seen.update(identities)

    for binding in bindings:
        bind(*binding)


def original_kotlin_source(revision, relative):
    """Read the original Git blob for a migrated Kotlin test or source file."""
    path = Path(relative)
    if (not re.fullmatch(r"[0-9a-f]{40}", revision) or path.is_absolute() or ".." in path.parts
            or path.suffix != ".kt" or not path.parts[0].startswith("nativecmpkit-")):
        raise ValueError("Expected an exact revision and a migrated Kotlin source path")
    module, *parts = path.parts
    source_root = parts.index("kotlin") + 1
    namespace = ["io", "github", "apdelrahman1911", "nativecmpkit"]
    suffix_start = source_root + len(namespace)
    if parts[source_root:suffix_start] != namespace:
        raise ValueError("Expected a Kotlin path in the NativeCmpKit namespace")
    source_set = "/".join(parts[:source_root])
    suffix = "/".join(parts[suffix_start:])
    roots = subprocess.check_output(["git", "ls-tree", "-d", "-z", "--name-only", revision], cwd=ROOT)
    modules = [name for name in roots.decode("utf-8").split("\0")
               if name.endswith("-" + module.removeprefix("nativecmpkit-"))]
    if len(modules) != 1:
        raise ValueError(f"Expected one original module for {module} at {revision}")
    source_paths = subprocess.check_output(
        ["git", "ls-tree", "-r", "-z", "--name-only", revision, "--", f"{modules[0]}/{source_set}"], cwd=ROOT,
    )
    entries = [name for name in source_paths.decode("utf-8").split("\0") if name.endswith("/" + suffix)]
    if len(entries) != 1:
        raise ValueError(f"Expected one original Kotlin path for {relative} at {revision}")
    historical = entries[0]
    return subprocess.check_output(["git", "show", f"{revision}:{historical}"], cwd=ROOT).decode("utf-8")


def migrated_kotlin_identity(source):
    """Apply only deliberate identity changes when comparing historical source."""
    package = re.search(r"(?m)^package ([\w.]+)$", source)
    if package is None or len(package[1].split(".")) < 4:
        raise ValueError("Expected a package declaration in the original Kotlin source")
    original_namespace = ".".join(package[1].split(".")[:3])
    original_brand = original_namespace.rsplit(".", 1)[1]
    return (source.replace(original_namespace, "io.github.apdelrahman1911.nativecmpkit")
            .replace(f"Experimental{original_brand.title()}UiApi", "ExperimentalNativeCmpKitUiApi")
            .replace(f"{original_brand.upper()}_IMAGE_PROFILE", "NATIVECMPKIT_IMAGE_PROFILE"))


def archived_source_controls(revision, methods=None, *, timeout=60, use_current_case=False):
    """Run named historical cases or a corrected case against an isolated Git snapshot."""
    if re.fullmatch(r"[0-9a-f]{40}", revision) is None:
        raise ValueError("A full historical commit is required")

    def decorate(owner):
        test_file = Path(sys.modules[owner.__module__].__file__).resolve()
        module = test_file.stem
        if use_current_case:
            relative_test = test_file.relative_to(ROOT)
            if relative_test.parent != Path("scripts/ci") or relative_test.as_posix() == PROTECTED:
                raise ValueError("A corrected case must be an owned CI test module")
        current_runner = Path("scripts/ci") / f"current_{module}.py"
        available = unittest.defaultTestLoader.getTestCaseNames(owner)
        selected = available if methods is None else methods
        if not selected or not set(selected) <= set(available) or len(set(selected)) != len(selected):
            raise ValueError("Historical controls must identify distinct existing test methods")
        source = None

        def snapshot():
            nonlocal source
            if source is not None:
                return source

            def clean():
                nonlocal source
                snapshot_context.__exit__(None, None, None)
                source = None

            snapshot_context = _source_snapshot(revision, ROOT)
            checkout = snapshot_context.__enter__()
            owner.addClassCleanup(clean)
            if use_current_case:
                # Leave the original case and every historical input byte intact.
                with (checkout / current_runner).open("xb") as test:
                    test.write(test_file.read_bytes())
            source = checkout
            return source

        def bind(method):
            @wraps(method)
            def run(self):
                checkout = snapshot()
                case = f"{module}.{owner.__name__}.{method.__name__}"
                if use_current_case:
                    invocation = [str(current_runner), "-v", f"{owner.__name__}.{method.__name__}"]
                else:
                    invocation = ["-m", "unittest", "-v", case]
                result = subprocess.run([sys.executable, "-B", *invocation], cwd=checkout,
                                        env=_environment(checkout), stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                        text=True, timeout=timeout)
                if (result.returncode != 0 or not re.search(r"(?m)^Ran 1 test in\b", result.stdout)
                        or not result.stdout.rstrip().endswith("\nOK")):
                    self.fail(f"Historical control {case} at {revision} exited {result.returncode}\n"
                              f"{indent(result.stdout[-4000:], '    ')}")
            return run

        def current_fixture(fixture):
            @wraps(fixture)
            def run(self):
                if self._testMethodName not in selected:
                    fixture(self)
            return run

        # Historical cases execute the original per-test fixtures in the child.
        # Current fixtures may mock subprocess and should only wrap current cases.
        owner.setUp = current_fixture(owner.setUp)
        owner.tearDown = current_fixture(owner.tearDown)
        for name in selected:
            setattr(owner, name, bind(getattr(owner, name)))
        return owner

    return decorate
