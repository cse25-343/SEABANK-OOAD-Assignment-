
package model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public abstract class Customer {

    protected String customerID;
    protected String name;
    protected String email;
    protected String address;
    protected String phone;

    // One customer can have multiple accounts
    protected List<Account> accounts = new ArrayList<>();

    public Customer(String customerID, String email,
                    String phone, String address) {
        this.customerID = customerID;
        this.email = email;
        this.phone = phone;
        this.address = address;
    }

    // Add an account to this customer
    public void setAccount(Account account) {
        if (account != null && !accounts.contains(account)) {
            accounts.add(account);
        }
    }

    // Get the customer's first account (backward compatibility)
    public Account getAccount() {
        if (accounts.isEmpty()) {
            return null;
        }
        return accounts.get(0);
    }

    // Get all accounts belonging to this customer
    public List<Account> getAccounts() {
        return Collections.unmodifiableList(accounts);
    }

    // Getters
    public String getCustomerID() {
        return customerID;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public String getAddress() {
        return address;
    }

    public String getPhone() {
        return phone;
    }
}
