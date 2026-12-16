"""
seed_data.py - what goes into a brand-new, empty database.

This is NOT fake customer data. It is only the starting set-up a real office
would type in on day one: a few services, a few counters and two logins.
The admin can rename, add or hide all of it later from Admin mode.

Pick the example with QUEUEEASE_PRESET=bank (default) or QUEUEEASE_PRESET=school.
"""

PRESETS = {
    "bank": {
        "org_name": "QueueEase Bank",
        # (name, ticket letter, short description, default minutes per customer)
        "services": [
            ("Cash Deposit", "D", "Pay money into an account", 4),
            ("Withdrawal", "W", "Take money out over the counter", 4),
            ("Account Opening", "A", "Open a new savings or current account", 15),
            ("Customer Care", "C", "Cards, complaints, statements and enquiries", 8),
        ],
        # (counter name, the ticket letters this counter serves)
        "counters": [
            ("Counter 1", ["D", "W"]),
            ("Counter 2", ["D", "W"]),
            ("Counter 3", ["A", "C"]),
        ],
    },
    "school": {
        "org_name": "QueueEase School Office",
        "services": [
            ("School Fees Enquiry", "F", "Payment confirmation and fee questions", 5),
            ("Transcript Request", "T", "Request or collect a transcript", 8),
            ("Admissions", "A", "Admission letters and enquiries", 10),
            ("ID Card", "I", "New or replacement student ID card", 6),
        ],
        "counters": [
            ("Desk 1", ["F", "T"]),
            ("Desk 2", ["F", "T"]),
            ("Desk 3", ["A", "I"]),
        ],
    },
}

# The two starting logins. CHANGE THESE PASSWORDS after the first login
# (Admin mode -> People -> new password).
DEFAULT_USERS = [
    # (username, password, role, display name)
    ("admin", "admin123", "admin", "Administrator"),
    ("staff1", "staff123", "staff", "Staff One"),
]
