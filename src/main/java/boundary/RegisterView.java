
package boundary;

import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import model.*;

import java.io.File;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class RegisterView {

    // Customer type
    @FXML private RadioButton individualRadio;
    @FXML private RadioButton companyRadio;

    // Individual details
    @FXML private VBox individualFields;
    @FXML private TextField fullNameField;
    @FXML private TextField nationalIdField;
    @FXML private TextField phoneField;
    @FXML private TextField emailField;

    // Company details
    @FXML private VBox companyFields;
    @FXML private TextField companyNameField;
    @FXML private TextField companyRegistrationField;
    @FXML private TextField companyPhoneField;
    @FXML private TextField companyEmailField;
    @FXML private TextField companyAddressField;

    // Account selection
    @FXML private CheckBox savingsAccountCheck;
    @FXML private CheckBox investmentAccountCheck;
    @FXML private CheckBox chequeAccountCheck;

    // Security
    @FXML private PasswordField passwordField;
    @FXML private PasswordField confirmPasswordField;

    // Other controls
    @FXML private Label fileLabel;
    @FXML private Label messageLabel;

    private File employmentFile;

    @FXML
    private void initialize() {

        // Make the radio buttons mutually exclusive
        ToggleGroup customerTypeGroup = new ToggleGroup();

        individualRadio.setToggleGroup(customerTypeGroup);
        companyRadio.setToggleGroup(customerTypeGroup);

        individualRadio.setSelected(true);

        showIndividualFields();
    }

    // Switch between Individual and Company registration
    @FXML
    private void onCustomerTypeChanged() {

        if (companyRadio.isSelected()) {
            showCompanyFields();
        } else {
            showIndividualFields();
        }

        messageLabel.setText("");
    }

    private void showIndividualFields() {
        individualFields.setVisible(true);
        individualFields.setManaged(true);

        companyFields.setVisible(false);
        companyFields.setManaged(false);
    }

    private void showCompanyFields() {
        companyFields.setVisible(true);
        companyFields.setManaged(true);

        individualFields.setVisible(false);
        individualFields.setManaged(false);
    }

    // Choose proof of employment
    @FXML
    private void onChooseFileClicked() {

        FileChooser chooser = new FileChooser();

        chooser.setTitle("Choose proof of employment");

        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter(
                        "Documents",
                        "*.pdf", "*.png", "*.jpg", "*.jpeg"
                )
        );

        employmentFile = chooser.showOpenDialog(
                messageLabel.getScene().getWindow()
        );

        if (employmentFile != null) {
            fileLabel.setText(employmentFile.getName());
        }
    }

    // Register customer and selected accounts
    @FXML
    private void onRegisterClicked() {

        String password = passwordField.getText();
        String confirmPassword = confirmPasswordField.getText();

        // Check password
        if (password == null || password.isEmpty()
                || confirmPassword == null || confirmPassword.isEmpty()) {

            showError("Please enter and confirm your password.");
            return;
        }

        if (!password.equals(confirmPassword)) {
            showError("Passwords do not match.");
            return;
        }

        if (password.length() < 4) {
            showError("Password must contain at least 4 characters.");
            return;
        }

        // Check account selection
        if (!savingsAccountCheck.isSelected()
                && !investmentAccountCheck.isSelected()
                && !chequeAccountCheck.isSelected()) {

            showError("Please select at least one account.");
            return;
        }

        try {

            Customer customer;

            // Create Individual customer
            if (individualRadio.isSelected()) {

                String fullName = fullNameField.getText().trim();
                String nationalId = nationalIdField.getText().trim();
                String phone = phoneField.getText().trim();
                String email = emailField.getText().trim();

                if (fullName.isEmpty() || nationalId.isEmpty()
                        || phone.isEmpty() || email.isEmpty()) {

                    showError("Please complete all individual details.");
                    return;
                }

                String[] names = fullName.split("\\s+", 2);

                String firstName = names[0];
                String lastName = names.length > 1 ? names[1] : "";

                customer = new Person(
                        nationalId,
                        email,
                        phone,
                        "",
                        firstName,
                        lastName
                );

            } else {

                // Create Company customer
                String companyName = companyNameField.getText().trim();
                String registrationNumber =
                        companyRegistrationField.getText().trim();

                String phone = companyPhoneField.getText().trim();
                String email = companyEmailField.getText().trim();
                String address = companyAddressField.getText().trim();

                if (companyName.isEmpty()
                        || registrationNumber.isEmpty()
                        || phone.isEmpty()
                        || email.isEmpty()
                        || address.isEmpty()) {

                    showError("Please complete all company details.");
                    return;
                }

                customer = new Company(
                        registrationNumber,
                        email,
                        phone,
                        address,
                        companyName,
                        registrationNumber
                );
            }

            // Prepare selected accounts
            List<Account> selectedAccounts = new ArrayList<>();

            String branch = "Gaborone";

            if (savingsAccountCheck.isSelected()) {

                String accountNumber = BankData.generateAccountNumber();

                Account savings = new SavingsAccount(
                        accountNumber,
                        0.0,
                        LocalDate.now(),
                        branch
                );

                selectedAccounts.add(savings);
            }

            if (investmentAccountCheck.isSelected()) {

                String accountNumber = BankData.generateAccountNumber();

                Account investment = new InvestmentAccount(
                        accountNumber,
                        500.0,
                        LocalDate.now(),
                        branch
                );

                selectedAccounts.add(investment);
            }

            if (chequeAccountCheck.isSelected()) {

                String accountNumber = BankData.generateAccountNumber();

                String employerDetails = employmentFile == null
                        ? "Not supplied"
                        : employmentFile.getName();

                Account cheque = new ChequeAccount(
                        accountNumber,
                        0.0,
                        LocalDate.now(),
                        branch,
                        employerDetails
                );

                selectedAccounts.add(cheque);
            }

            // Save customer and all selected accounts
            BankData.register(
                    customer,
                    selectedAccounts,
                    password
            );

            // Save opening transaction for each account
            for (Account account : selectedAccounts) {

                BankData.addHistory(
                        account,
                        "Account opened",
                        account.getBalance(),
                        "OPENING"
                );
            }

            // Display all generated account numbers
            StringBuilder result = new StringBuilder();

            result.append("Registration successful!\n");
            result.append("Your account numbers:\n");

            for (Account account : selectedAccounts) {

                result.append(account.getClass().getSimpleName())
                        .append(": ")
                        .append(account.getAccountNumber())
                        .append("\n");
            }

            messageLabel.setStyle(
                    "-fx-text-fill: #1e8449; -fx-font-weight: bold;"
            );

            messageLabel.setText(result.toString());

        } catch (RuntimeException ex) {

            showError(
                    ex.getMessage() == null
                            ? "Registration failed. Please try again."
                            : ex.getMessage()
            );
        }
    }

    private void showError(String message) {

        messageLabel.setStyle("-fx-text-fill: #c0392b;");
        messageLabel.setText(message);
    }

    // Return to login
    @FXML
    private void onBackClicked() {

        Main.show(
                "login.fxml",
                "Seabank - Login",
                780,
                640
        );
    }
}
