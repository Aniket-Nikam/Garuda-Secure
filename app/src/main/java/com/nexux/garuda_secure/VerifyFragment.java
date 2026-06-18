package com.nexux.garuda_secure;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.cardview.widget.CardView;
import androidx.fragment.app.Fragment;
import com.google.android.material.button.MaterialButton;

public class VerifyFragment extends Fragment {

    private CardView cardVerifyContent, cardVerifyCall;
    private CardView cardCheckLink, carddeepfakeContent;
    private CardView cardReportCybercrime, cardReportSanchar, cardCall1930;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_verify, container, false);

        initializeViews(view);
        setupClickListeners();

        return view;
    }

    private void initializeViews(View view) {
        // Main verification cards
        cardVerifyContent = view.findViewById(R.id.card_verify_content);
        carddeepfakeContent = view.findViewById(R.id.card_deepfake_detector);
//        cardVerifyCall = view.findViewById(R.id.card_verify_call);

        // More protection tools
        cardCheckLink = view.findViewById(R.id.card_check_link);
//        cardVerifyUpi = view.findViewById(R.id.card_verify_upi);

        // Government reporting
        cardReportCybercrime = view.findViewById(R.id.card_report_cybercrime);
        cardReportSanchar = view.findViewById(R.id.card_report_sanchar);
        cardCall1930 = view.findViewById(R.id.card_call_1930);
    }

    private void setupClickListeners() {
        // Main verification features
        cardVerifyContent.setOnClickListener(v -> openVerifyContentActivity());
        carddeepfakeContent.setOnClickListener(v -> openVerifyCallActivity());

        // More protection tools
        cardCheckLink.setOnClickListener(v -> openCheckLinkActivity());
//        cardVerifyUpi.setOnClickListener(v -> openVerifyUpiActivity());

        // Government reporting - Show custom dialog before opening external links
        cardReportCybercrime.setOnClickListener(v ->
                showCustomExternalLinkDialog(
                        "https://cybercrime.gov.in/",
                        "Cybercrime Portal",
                        "cybercrime.gov.in",
                        R.drawable.ic_gov_india));

        cardReportSanchar.setOnClickListener(v ->
                showCustomExternalLinkDialog(
                        "https://sancharsaathi.gov.in/",
                        "Sanchar Saathi Portal",
                        "sancharsaathi.gov.in",
                        R.drawable.ic_phone_report));

        cardCall1930.setOnClickListener(v -> dialEmergencyNumber("1930"));
    }

    /**
     * Show a professional custom dialog before opening external links
     */
    private void showCustomExternalLinkDialog(String url, String websiteName,
                                              String displayUrl, int iconResource) {
        // Create custom dialog
        Dialog dialog = new Dialog(requireContext());
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_external_link);
        dialog.setCancelable(true);

        // Make dialog background transparent for rounded corners
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
        }

        // Find views
        ImageView dialogIcon = dialog.findViewById(R.id.dialogIcon);
        TextView dialogTitle = dialog.findViewById(R.id.dialogTitle);
        TextView dialogMessage = dialog.findViewById(R.id.dialogMessage);
        TextView dialogWebsiteName = dialog.findViewById(R.id.dialogWebsiteName);
        TextView dialogWebsiteUrl = dialog.findViewById(R.id.dialogWebsiteUrl);
        MaterialButton btnCancel = dialog.findViewById(R.id.btnCancel);
        MaterialButton btnContinue = dialog.findViewById(R.id.btnContinue);

        // Set content
        dialogIcon.setImageResource(iconResource);
        dialogTitle.setText("Leaving App");
        dialogMessage.setText("You're about to open an external website in your browser.");
        dialogWebsiteName.setText(websiteName);
        dialogWebsiteUrl.setText(displayUrl);

        // Handle button clicks
        btnCancel.setOnClickListener(v -> dialog.dismiss());

        btnContinue.setOnClickListener(v -> {
            dialog.dismiss();
            openWebsite(url, websiteName);
        });

        // Show dialog
        dialog.show();
    }

    // Open verification activities
    private void openVerifyContentActivity() {
        Intent intent = new Intent(getActivity(), VerifyContentActivity.class);
        startActivity(intent);
    }

    private void openVerifyCallActivity() {
       Intent intent = new Intent(getActivity() , ActivityDeepFake.class);
       startActivity(intent);
    }

    private void openCheckLinkActivity() {
        Intent intent = new Intent(getActivity(), CheckLinkActivity.class);
        startActivity(intent);
    }

    private void openVerifyUpiActivity() {
        showFeatureComingSoon("UPI ID Verification");
        // TODO: Implement VerifyUpiActivity
        // Intent intent = new Intent(getActivity(), VerifyUpiActivity.class);
        // startActivity(intent);
    }

    /**
     * Open government websites in browser
     */
    private void openWebsite(String url, String websiteName) {
        try {
            Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            browserIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(browserIntent);
        } catch (Exception e) {
            showErrorToast("Unable to open " + websiteName +
                    ". Please check your internet connection or install a web browser.");
        }
    }

    /**
     * Dial emergency helpline
     */
    private void dialEmergencyNumber(String number) {
        try {
            Intent dialIntent = new Intent(Intent.ACTION_DIAL);
            dialIntent.setData(Uri.parse("tel:" + number));
            startActivity(dialIntent);
        } catch (Exception e) {
            showErrorToast("Unable to dial " + number + ". Please dial manually.");
        }
    }

    /**
     * Show coming soon toast for unimplemented features
     */
    private void showFeatureComingSoon(String featureName) {
        Toast.makeText(getContext(),
                featureName + " - Coming Soon",
                Toast.LENGTH_SHORT).show();
    }

    /**
     * Show error toast
     */
    private void showErrorToast(String message) {
        Toast.makeText(getContext(), message, Toast.LENGTH_LONG).show();
    }
}