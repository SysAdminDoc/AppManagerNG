// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.misc;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import io.github.muntashirakon.AppManager.R;

/**
 * @see android.sun.security.x509.OIDMap
 */
public class OidMap {
    private static final Map<String, String> oidNameMap = new HashMap<>();
    private static final Map<String, Integer> oidDescriptionMap = new HashMap<>();

    static {
        put("2.5.29.9", "subjectDirectoryAttributes",
                R.string.oid_desc_subject_directory_attributes);

        put("2.5.29.14", "subjectKeyIdentifier",
                R.string.oid_desc_subject_key_identifier);
        put("2.5.29.15", "keyUsage",
                R.string.oid_desc_key_usage);
        put("2.5.29.16", "privateKeyUsagePeriod",
                R.string.oid_desc_private_key_usage_period);
        put("2.5.29.17", "subjectAltName",
                R.string.oid_desc_subject_alt_name);
        put("2.5.29.18", "issuerAltName",
                R.string.oid_desc_issuer_alt_name);
        put("2.5.29.19", "basicConstraints",
                R.string.oid_desc_basic_constraints);
        put("2.5.29.20", "cRLNumber",
                R.string.oid_desc_crl_number);
        put("2.5.29.21", "reasonCode",
                R.string.oid_desc_reason_code);

        put("2.5.29.23", "instructionCode",
                R.string.oid_desc_instruction_code);
        put("2.5.29.24", "invalidityDate",
                R.string.oid_desc_invalidity_date);

        put("2.5.29.27", "deltaCRLIndicator",
                R.string.oid_desc_delta_crl_indicator);
        put("2.5.29.28", "issuingDistributionPoint",
                R.string.oid_desc_issuing_distribution_point);
        put("2.5.29.29", "certificateIssuer",
                R.string.oid_desc_certificate_issuer);
        put("2.5.29.30", "nameConstraints",
                R.string.oid_desc_name_constraints);
        put("2.5.29.31", "cRLDistributionPoints",
                R.string.oid_desc_crl_distribution_points);
        put("2.5.29.32", "certificatePolicies",
                R.string.oid_desc_certificate_policies);
        put("2.5.29.33", "policyMappings",
                R.string.oid_desc_policy_mappings);

        put("2.5.29.35", "authorityKeyIdentifier",
                R.string.oid_desc_authority_key_identifier);
        put("2.5.29.36", "policyConstraints",
                R.string.oid_desc_policy_constraints);
        put("2.5.29.37", "extKeyUsage",
                R.string.oid_desc_ext_key_usage);
        put("2.5.29.38", "authorityAttributeIdentifier",
                R.string.oid_desc_authority_attribute_identifier);
        put("2.5.29.39", "roleSpecCertIdentifier",
                R.string.oid_desc_role_spec_cert_identifier);
        put("2.5.29.40", "cRLStreamIdentifier",
                R.string.oid_desc_crl_stream_identifier);
        put("2.5.29.41", "basicAttConstraints",
                R.string.oid_desc_basic_att_constraints);
        put("2.5.29.42", "delegatedNameConstraints",
                R.string.oid_desc_delegated_name_constraints);
        put("2.5.29.43", "timeSpecification",
                R.string.oid_desc_time_specification);
        put("2.5.29.44", "cRLScope",
                R.string.oid_desc_crl_scope);
        put("2.5.29.45", "statusReferrals",
                R.string.oid_desc_status_referrals);
        put("2.5.29.46", "freshestCRL",
                R.string.oid_desc_freshest_crl);
        put("2.5.29.47", "orderedList",
                R.string.oid_desc_ordered_list);
        put("2.5.29.48", "attributeDescriptor",
                R.string.oid_desc_attribute_descriptor);
        put("2.5.29.49", "userNotice",
                R.string.oid_desc_user_notice);
        put("2.5.29.50", "sOAIdentifier",
                R.string.oid_desc_soa_identifier);
        put("2.5.29.51", "baseUpdateTime",
                R.string.oid_desc_base_update_time);
        put("2.5.29.52", "acceptableCertPolicies",
                R.string.oid_desc_acceptable_cert_policies);
        put("2.5.29.53", "deltaInfo",
                R.string.oid_desc_delta_info);
        put("2.5.29.54", "inhibitAnyPolicy",
                R.string.oid_desc_inhibit_any_policy);
        put("2.5.29.55", "targetInformation",
                R.string.oid_desc_target_information);
        put("2.5.29.56", "noRevAvail",
                R.string.oid_desc_no_rev_avail);
        put("2.5.29.57", "acceptablePrivilegePolicies",
                R.string.oid_desc_acceptable_privilege_policies);

        put("2.5.29.61", "indirectIssuer",
                R.string.oid_desc_indirect_issuer);

        put("1.3.6.1.5.5.7.1.1", "AuthorityInfoAccess",
                R.string.oid_desc_authority_info_access);
        put("1.3.6.1.5.5.7.1.11", "SubjectInfoAccess",
                R.string.oid_desc_subject_info_access);
        put("1.3.6.1.5.5.7.48.1.5", "OCSPNoCheck",
                R.string.oid_desc_ocsp_no_check);
    }

    @Nullable
    public static String getName(@NonNull String oid) {
        return oidNameMap.get(oid);
    }

    /** What the extension is for, as a string resource so it follows the app language, or 0 when unknown. */
    @StringRes
    public static int getDescriptionRes(@NonNull String oid) {
        Integer description = oidDescriptionMap.get(oid);
        return description != null ? description : 0;
    }

    @NonNull
    static Set<String> getKnownOids() {
        return Collections.unmodifiableSet(oidNameMap.keySet());
    }

    private static void put(@NonNull String oid, @NonNull String name, @StringRes int description) {
        oidNameMap.put(oid, name);
        oidDescriptionMap.put(oid, description);
    }
}
