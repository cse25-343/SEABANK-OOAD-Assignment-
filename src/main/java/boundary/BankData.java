
package boundary;

import database.DatabaseManager;
import model.*;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.*;

import java.util.Base64;

public final class BankData {

    private BankData() {}

    public static final class User {
        private final Customer customer;
        private final String password;
        private final String salt;
        private final String passwordHash;

        User(Customer customer, String password, String salt, String passwordHash) {
            this.customer = customer;
            this.password = password;
            this.salt = salt;
            this.passwordHash = passwordHash;
        }

        public Customer getCustomer() {
            return customer;
        }

        public String getPassword() {
            return password;
        }
    }

    public static final class HistoryItem {
        private final LocalDate date;
        private final String description;
        private final double amount;
        private final String type;

        public HistoryItem(LocalDate date, String description,
                           double amount, String type) {
            this.date = date;
            this.description = description;
            this.amount = amount;
            this.type = type;
        }

        public LocalDate getDate() { return date; }
        public String getDescription() { return description; }
        public double getAmount() { return amount; }
        public String getType() { return type; }
    }

    private static final Map<String, User> usersByAccount = new LinkedHashMap<>();
    private static final Map<String, Account> accounts = new LinkedHashMap<>();
    private static final Map<String, List<HistoryItem>> historyByAccount =
            new HashMap<>();

    private static User currentUser;
    private static int nextAccountNumber = 100001;

    static {
        try {
            DatabaseManager.initialize();

            // Add customer details needed for Individual and Company accounts.
            try (Connection con = DatabaseManager.getConnection();
                 Statement st = con.createStatement()) {

                st.execute("""
                    ALTER TABLE customers
                    ADD COLUMN IF NOT EXISTS customer_type
                    VARCHAR(20) DEFAULT 'Individual'
                    """);

                st.execute("""
                    ALTER TABLE customers
                    ADD COLUMN IF NOT EXISTS company_name VARCHAR(150)
                    """);

                st.execute("""
                    ALTER TABLE customers
                    ADD COLUMN IF NOT EXISTS registration_number VARCHAR(100)
                    """);
            }

            loadSavedAccounts();
            nextAccountNumber = DatabaseManager.getNextAccountNumber();

        } catch (Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    public static User getCurrentUser() {
        return currentUser;
    }

    public static void setCurrentUser(User user) {
        currentUser = user;
    }

    public static String generateAccountNumber() {
        return String.valueOf(nextAccountNumber++);
    }

    // Compatibility method for registering one account.
    public static void register(Customer customer, Account account,
                                String password) {
        register(customer, Collections.singletonList(account), password);
    }

    // Register one customer with multiple accounts.
    public static void register(Customer customer,
                                Collection<Account> customerAccounts,
                                String password) {

        if (customer == null || customerAccounts == null
                || customerAccounts.isEmpty()) {
            throw new IllegalArgumentException(
                    "Customer and at least one account are required.");
        }

        if (password == null || password.length() < 4) {
            throw new IllegalArgumentException(
                    "Password must contain at least 4 characters.");
        }

        List<Account> accountList = new ArrayList<>(customerAccounts);
        Set<String> accountNumbers = new HashSet<>();

        for (Account account : accountList) {
            if (account == null) {
                throw new IllegalArgumentException(
                        "An account cannot be empty.");
            }

            if (!accountNumbers.add(account.getAccountNumber())
                    || accounts.containsKey(account.getAccountNumber())) {
                throw new IllegalArgumentException(
                        "Account number already exists.");
            }
        }

        String salt = createSalt();

        try {
            String hash = hashPassword(password, salt);

            String firstName = "";
            String surname = "";
            String customerType = "Individual";
            String companyName = null;
            String registrationNumber = null;

            if (customer instanceof Person person) {
                firstName = person.getFirstName();
                surname = person.getLastName();

            } else if (customer instanceof Company company) {
                customerType = "Company";
                companyName = company.getCompanyName();
                registrationNumber = company.getRegistrationNumber();
                firstName = companyName;
                surname = "Company";
            }

            // Save the customer once.
            try (Connection con = DatabaseManager.getConnection()) {

                con.setAutoCommit(false);

                try {
                    long customerId;

                    String customerSql = """
                        INSERT INTO customers
                        (first_name, surname, email, phone, customer_ref,
                         address, password_salt, password_hash,
                         customer_type, company_name, registration_number)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """;

                    try (PreparedStatement ps = con.prepareStatement(
                            customerSql, Statement.RETURN_GENERATED_KEYS)) {

                        ps.setString(1, firstName);
                        ps.setString(2, surname);
                        ps.setString(3, customer.getEmail());
                        ps.setString(4, customer.getPhone());
                        ps.setString(5, customer.getCustomerID());
                        ps.setString(6, customer.getAddress());
                        ps.setString(7, salt);
                        ps.setString(8, hash);
                        ps.setString(9, customerType);
                        ps.setString(10, companyName);
                        ps.setString(11, registrationNumber);

                        ps.executeUpdate();

                        try (ResultSet keys = ps.getGeneratedKeys()) {
                            if (!keys.next()) {
                                throw new SQLException(
                                        "Customer ID was not generated.");
                            }

                            customerId = keys.getLong(1);
                        }
                    }

                    // Link all accounts to the same customer ID.
                    String accountSql = """
                        INSERT INTO accounts
                        (account_number, customer_id, account_type,
                         balance, branch, date_opened, employer_details)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """;

                    try (PreparedStatement ps =
                                 con.prepareStatement(accountSql)) {

                        for (Account account : accountList) {

                            ps.setString(1, account.getAccountNumber());
                            ps.setLong(2, customerId);
                            ps.setString(3, accountType(account));

                            ps.setBigDecimal(4,
                                    java.math.BigDecimal.valueOf(
                                            account.getBalance()));

                            ps.setString(5, account.getBranch());

                            ps.setDate(6, java.sql.Date.valueOf(
                                    account.getDateOpened()));

                            String employer =
                                    account instanceof ChequeAccount cheque
                                            ? cheque.getEmployerDetails()
                                            : null;

                            ps.setString(7, employer);
                            ps.addBatch();
                        }

                        ps.executeBatch();
                    }

                    con.commit();

                } catch (Exception e) {
                    con.rollback();
                    throw e;

                } finally {
                    con.setAutoCommit(true);
                }
            }

            // Update application memory after successful database saving.
            for (Account account : accountList) {

                customer.setAccount(account);

                User user = new User(customer, password, salt, hash);

                usersByAccount.put(account.getAccountNumber(), user);
                accounts.put(account.getAccountNumber(), account);

                historyByAccount.put(
                        account.getAccountNumber(), new ArrayList<>());
            }

        } catch (Exception e) {
            throw new RuntimeException(
                    "Could not save registration: " + e.getMessage(), e);
        }
    }

    public static User login(String accountNumber, String password) {

        if (accountNumber == null || password == null) {
            return null;
        }

        User user = usersByAccount.get(accountNumber.trim());

        if (user == null) {
            return null;
        }

        try {
            if (verifyPassword(password, user.salt, user.passwordHash)) {
                currentUser = user;
                return user;
            }

        } catch (Exception e) {
            throw new RuntimeException(
                    "Could not verify login: " + e.getMessage(), e);
        }

        return null;
    }

    // Load saved accounts and group them by customer.
    private static void loadSavedAccounts() throws SQLException {

        String sql = """
            SELECT c.customer_id, c.first_name, c.surname, c.email,
                   c.phone, c.customer_ref, c.address,
                   c.password_salt, c.password_hash,
                   c.customer_type, c.company_name, c.registration_number,
                   a.account_number, a.account_type, a.balance,
                   a.branch, a.date_opened, a.employer_details
            FROM customers c
            JOIN accounts a ON a.customer_id = c.customer_id
            ORDER BY c.customer_id, a.account_number
            """;

        Map<Long, Customer> customersById = new HashMap<>();

        try (Connection con = DatabaseManager.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {

                long customerId = rs.getLong("customer_id");
                Customer customer = customersById.get(customerId);

                if (customer == null) {

                    String type = rs.getString("customer_type");
                    String customerRef = rs.getString("customer_ref");
                    String email = rs.getString("email");
                    String phone = rs.getString("phone");
                    String address = rs.getString("address");

                    if ("Company".equalsIgnoreCase(type)) {

                        customer = new Company(
                                customerRef,
                                email,
                                phone,
                                address == null ? "" : address,
                                rs.getString("company_name"),
                                rs.getString("registration_number")
                        );

                    } else {

                        customer = new Person(
                                customerRef,
                                email,
                                phone,
                                address == null ? "" : address,
                                rs.getString("first_name"),
                                rs.getString("surname")
                        );
                    }

                    customersById.put(customerId, customer);
                }

                String number = rs.getString("account_number");
                String type = rs.getString("account_type");

                double balance = rs.getBigDecimal("balance").doubleValue();

                java.sql.Date sqlDate = rs.getDate("date_opened");

                LocalDate opened = sqlDate == null
                        ? LocalDate.now()
                        : sqlDate.toLocalDate();

                String branch = rs.getString("branch");
                Account account;

                if ("Cheque".equalsIgnoreCase(type)) {

                    account = new ChequeAccount(
                            number, balance, opened, branch,
                            rs.getString("employer_details"));

                } else if ("Investment".equalsIgnoreCase(type)) {

                    account = new InvestmentAccount(
                            number, balance, opened, branch);

                } else {

                    account = new SavingsAccount(
                            number, balance, opened, branch);
                }

                customer.setAccount(account);

                String salt = rs.getString("password_salt");
                String hash = rs.getString("password_hash");

                if (salt != null && hash != null) {
                    usersByAccount.put(
                            number, new User(customer, "", salt, hash));
                }

                accounts.put(number, account);

                List<HistoryItem> history = new ArrayList<>();

                for (Map<String, Object> tx :
                        DatabaseManager.loadTransactions(number)) {

                    Timestamp timestamp =
                            (Timestamp) tx.get("transaction_date");

                    LocalDate date = timestamp == null
                            ? LocalDate.now()
                            : timestamp.toLocalDateTime().toLocalDate();

                    history.add(new HistoryItem(
                            date,
                            (String) tx.get("description"),
                            ((java.math.BigDecimal) tx.get("amount"))
                                    .doubleValue(),
                            (String) tx.get("transaction_type")
                    ));
                }

                historyByAccount.put(number, history);
            }
        }
    }

    private static String accountType(Account account) {
        if (account instanceof ChequeAccount) return "Cheque";
        if (account instanceof InvestmentAccount) return "Investment";
        return "Savings";
    }

    private static String createSalt() {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        return Base64.getEncoder().encodeToString(salt);
    }

    private static String hashPassword(String password, String salt)
            throws Exception {

        byte[] saltBytes = Base64.getDecoder().decode(salt);

        PBEKeySpec spec = new PBEKeySpec(
                password.toCharArray(), saltBytes, 120000, 256);

        try {
            byte[] hash = SecretKeyFactory
                    .getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec)
                    .getEncoded();

            return Base64.getEncoder().encodeToString(hash);

        } finally {
            spec.clearPassword();
        }
    }

    private static boolean verifyPassword(
            String password, String salt, String expected)
            throws Exception {

        return hashPassword(password, salt).equals(expected);
    }

    public static Account getAccount(String accountNumber) {
        return accounts.get(accountNumber);
    }

    // Return all accounts belonging to the logged-in customer.
    public static Collection<Account> getCurrentAccounts() {

        if (currentUser == null) {
            return Collections.emptyList();
        }

        return currentUser.getCustomer().getAccounts();
    }

    public static void addHistory(Account account, String description,
                                  double amount, String type) {

        if (account == null) return;

        HistoryItem item = new HistoryItem(
                LocalDate.now(), description, amount, type);

        historyByAccount
                .computeIfAbsent(account.getAccountNumber(),
                        k -> new ArrayList<>())
                .add(item);

        try {
            DatabaseManager.addTransaction(
                    account.getAccountNumber(), type, amount, description);

        } catch (SQLException e) {
            throw new RuntimeException(
                    "Could not save transaction: " + e.getMessage(), e);
        }
    }

    public static List<HistoryItem> getHistory(Account account) {

        if (account == null) {
            return Collections.emptyList();
        }

        return new ArrayList<>(
                historyByAccount.getOrDefault(
                        account.getAccountNumber(),
                        Collections.emptyList()));
    }

    public static void saveBalance(Account account) {

        if (account == null) return;

        try {
            DatabaseManager.updateBalance(
                    account.getAccountNumber(), account.getBalance());

        } catch (SQLException e) {
            throw new RuntimeException(
                    "Could not save account balance: " + e.getMessage(), e);
        }
    }

    public static void logout() {
        currentUser = null;
    }
}
