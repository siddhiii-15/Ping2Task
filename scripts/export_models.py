"""
Re-export ONNX models using old-style (TorchScript-based) exporter.
This produces full-weight models compatible with ONNX Runtime on Android.
"""

import torch
import torch.nn as nn
from torch.utils.data import DataLoader, TensorDataset
from transformers import AutoTokenizer, AutoModelForSequenceClassification, AutoModelForTokenClassification
import os
import warnings
warnings.filterwarnings("ignore")

# Force legacy exporter
os.environ["TORCH_ONNX_USE_NEW_EXPORTER"] = "0"

OUTPUT_DIR = "../app/src/main/assets/models"
MAX_SEQ_LENGTH = 128

INTENT_DATA = [
    ('Remind me to submit the report by Friday', 1), ('Dont forget to buy groceries', 1),
    ('Meeting with Raj tomorrow at 10 AM', 1), ('Call the dentist ASAP', 1),
    ('Can you pick up the kids at 3', 1), ('Please review the PR before EOD', 1),
    ('Submit the assignment by Monday', 1), ('Schedule a meeting with the team', 1),
    ('Book a flight for next week', 1), ('Pay the electricity bill today', 1),
    ('Fix the bug in the login page', 1), ('Send the invoice to the client', 1),
    ('Complete the presentation slides', 1), ('Update the project documentation', 1),
    ('Prepare the quarterly report', 1), ('Order supplies for the office', 1),
    ('Clean the garage this weekend', 1), ('Return the library books', 1),
    ('Confirm the restaurant reservation', 1), ('Upload the photos to the drive', 1),
    ('Need to finish the homework', 1), ('Have to call mom today', 1),
    ('Must renew my passport', 1), ('Remember to water the plants', 1),
    ('Visit the doctor tomorrow', 1), ('Deliver the package by 5 PM', 1),
    ('Plan the birthday party', 1), ('Cancel the subscription', 1),
    ('Attend the webinar at 2 PM', 1), ('Write the blog post draft', 1),
    ('Take out the trash tonight', 1), ('Drop off the dry cleaning', 1),
    ('Go to the bank before it closes', 1), ('Print the boarding passes', 1),
    ('Renew my gym membership', 1), ('Pick up the medicine from pharmacy', 1),
    ('Set up the new monitor', 1), ('Backup all my files today', 1),
    ('Talk to the professor after class', 1), ('Submit the tax documents this week', 1),
    ('haha thats so funny', 0), ('Good morning everyone', 0),
    ('shared a photo', 0), ('ok sounds good', 0),
    ('thanks for letting me know', 0), ('lol thats hilarious', 0),
    ('hey how are you', 0), ('yeah I agree', 0),
    ('nice work', 0), ('thats great news', 0),
    ('see you later', 0), ('no problem', 0),
    ('sure thing', 0), ('happy birthday', 0),
    ('congratulations on the promotion', 0), ('Im doing well', 0),
    ('whats up', 0), ('hello there', 0),
    ('good night everyone', 0), ('sent a photo', 0),
    ('shared a video', 0), ('missed call from John', 0),
    ('voice message', 0), ('sticker', 0),
    ('wow thats amazing', 0), ('cool story bro', 0),
    ('oh I see', 0), ('alright then', 0),
    ('lmao thats crazy', 0), ('yes I think so too', 0),
    ('nah not really', 0), ('that was fun', 0),
    ('looking forward to it', 0), ('thank you so much', 0),
    ('youre welcome', 0), ('have a nice day', 0),
    ('take care', 0), ('bye see you tomorrow', 0),
    ('great job on the project', 0), ('love this', 0),
]

NER_DATA = [
    ("submit the report by friday",
     {"submit": "ACTION", "report": "OBJECT", "friday": "DATE"}),
    ("buy groceries",
     {"buy": "ACTION", "groceries": "OBJECT"}),
    ("meeting with raj tomorrow at 10 am",
     {"meeting": "EVENT", "raj": "PERSON", "tomorrow": "TIME", "10": "TIME"}),
    ("call the dentist",
     {"call": "ACTION", "dentist": "OBJECT"}),
    ("pick up the kids at 3",
     {"pick": "ACTION", "up": "ACTION", "kids": "OBJECT", "3": "TIME"}),
    ("review the pr before eod",
     {"review": "ACTION", "pr": "OBJECT", "eod": "TIME"}),
    ("send the invoice to john",
     {"send": "ACTION", "invoice": "OBJECT", "john": "PERSON"}),
    ("schedule meeting with sarah tomorrow",
     {"schedule": "ACTION", "meeting": "EVENT", "sarah": "PERSON", "tomorrow": "TIME"}),
    ("book flight for march 20",
     {"book": "ACTION", "flight": "OBJECT", "march": "DATE", "20": "DATE"}),
    ("appointment with dr smith at 2 pm",
     {"appointment": "EVENT", "dr": "PERSON", "smith": "PERSON", "2": "TIME"}),
    ("pay the electricity bill today",
     {"pay": "ACTION", "electricity": "OBJECT", "bill": "OBJECT", "today": "TIME"}),
    ("fix the bug in the login page",
     {"fix": "ACTION", "bug": "OBJECT"}),
    ("prepare the quarterly report",
     {"prepare": "ACTION", "quarterly": "OBJECT", "report": "OBJECT"}),
    ("deliver the package by 5 pm",
     {"deliver": "ACTION", "package": "OBJECT", "5": "TIME"}),
    ("visit the doctor tomorrow",
     {"visit": "ACTION", "doctor": "OBJECT", "tomorrow": "TIME"}),
    ("attend the webinar at 2 pm",
     {"attend": "ACTION", "webinar": "EVENT", "2": "TIME"}),
    ("contact the landlord about the leak",
     {"contact": "ACTION", "landlord": "PERSON"}),
    ("cancel the subscription",
     {"cancel": "ACTION", "subscription": "OBJECT"}),
    ("register for the conference",
     {"register": "ACTION", "conference": "EVENT"}),
    ("complete the presentation slides",
     {"complete": "ACTION", "presentation": "OBJECT", "slides": "OBJECT"}),
]


def train_and_export_intent():
    print("═══════════════════════════════════════")
    print("  Training + Exporting Intent Classifier")
    print("═══════════════════════════════════════")

    tokenizer = AutoTokenizer.from_pretrained("sentence-transformers/all-MiniLM-L6-v2")
    model = AutoModelForSequenceClassification.from_pretrained(
        "sentence-transformers/all-MiniLM-L6-v2", num_labels=2, ignore_mismatched_sizes=True
    )

    texts = [t for t, _ in INTENT_DATA]
    labels = [l for _, l in INTENT_DATA]
    enc = tokenizer(texts, truncation=True, padding="max_length", max_length=MAX_SEQ_LENGTH, return_tensors="pt")
    ds = TensorDataset(enc["input_ids"], enc["attention_mask"], torch.tensor(labels))
    loader = DataLoader(ds, batch_size=8, shuffle=True)

    optimizer = torch.optim.AdamW(model.parameters(), lr=2e-5)
    model.train()
    for epoch in range(10):
        correct = total = 0
        for ids, mask, lab in loader:
            optimizer.zero_grad()
            out = model(input_ids=ids, attention_mask=mask, labels=lab)
            out.loss.backward()
            optimizer.step()
            correct += (torch.argmax(out.logits, 1) == lab).sum().item()
            total += lab.size(0)
        print(f"  Epoch {epoch+1}/10 — Acc: {correct/total*100:.0f}%")

    model.eval()

    # Create proper dummy inputs with FIXED shapes
    dummy_ids = torch.ones(1, MAX_SEQ_LENGTH, dtype=torch.long)
    dummy_mask = torch.ones(1, MAX_SEQ_LENGTH, dtype=torch.long)

    out_path = f"{OUTPUT_DIR}/intent_classifier.onnx"

    # Use the LEGACY TorchScript-based exporter
    with torch.no_grad():
        torch.onnx.export(
            model,
            (dummy_ids, dummy_mask),
            out_path,
            export_params=True,
            opset_version=14,
            do_constant_folding=True,
            input_names=["input_ids", "attention_mask"],
            output_names=["logits"],
            dynamic_axes={
                "input_ids": {0: "batch_size"},
                "attention_mask": {0: "batch_size"},
                "logits": {0: "batch_size"}
            },
            dynamo=False
        )

    sz = os.path.getsize(out_path) / 1024 / 1024
    print(f"  ✅ Intent classifier: {out_path} ({sz:.1f} MB)")
    return sz


def train_and_export_ner():
    print("\n═══════════════════════════════════════")
    print("  Training + Exporting NER Model")
    print("═══════════════════════════════════════")

    label_list = ["O", "ACTION", "OBJECT", "PERSON", "TIME", "DATE", "EVENT"]
    label_to_id = {l: i for i, l in enumerate(label_list)}

    tokenizer = AutoTokenizer.from_pretrained("distilbert-base-uncased")
    model = AutoModelForTokenClassification.from_pretrained(
        "distilbert-base-uncased", num_labels=len(label_list), ignore_mismatched_sizes=True
    )

    all_ids, all_masks, all_labels = [], [], []
    for text, entity_map in NER_DATA:
        enc = tokenizer(text, truncation=True, padding="max_length", max_length=MAX_SEQ_LENGTH, return_tensors="pt")
        tokens = tokenizer.tokenize(text)
        words = text.lower().split()
        labels = [label_to_id["O"]] * MAX_SEQ_LENGTH
        token_idx = 1
        for word in words:
            wt = tokenizer.tokenize(word)
            label = entity_map.get(word.lower(), "O")
            for _ in wt:
                if token_idx < MAX_SEQ_LENGTH - 1:
                    labels[token_idx] = label_to_id[label]
                    token_idx += 1
        all_ids.append(enc["input_ids"].squeeze(0))
        all_masks.append(enc["attention_mask"].squeeze(0))
        all_labels.append(torch.tensor(labels))

    ds = TensorDataset(torch.stack(all_ids), torch.stack(all_masks), torch.stack(all_labels))
    loader = DataLoader(ds, batch_size=8, shuffle=True)

    optimizer = torch.optim.AdamW(model.parameters(), lr=2e-5)
    model.train()
    for epoch in range(15):
        total_loss = 0
        for ids, mask, lab in loader:
            optimizer.zero_grad()
            out = model(input_ids=ids, attention_mask=mask, labels=lab)
            out.loss.backward()
            optimizer.step()
            total_loss += out.loss.item()
        print(f"  Epoch {epoch+1}/15 — Loss: {total_loss/len(loader):.4f}")

    model.eval()

    dummy_ids = torch.ones(1, MAX_SEQ_LENGTH, dtype=torch.long)
    dummy_mask = torch.ones(1, MAX_SEQ_LENGTH, dtype=torch.long)

    out_path = f"{OUTPUT_DIR}/ner_model.onnx"

    with torch.no_grad():
        torch.onnx.export(
            model,
            (dummy_ids, dummy_mask),
            out_path,
            export_params=True,
            opset_version=14,
            do_constant_folding=True,
            input_names=["input_ids", "attention_mask"],
            output_names=["logits"],
            dynamic_axes={
                "input_ids": {0: "batch_size"},
                "attention_mask": {0: "batch_size"},
                "logits": {0: "batch_size"}
            },
            dynamo=False
        )

    sz = os.path.getsize(out_path) / 1024 / 1024
    print(f"  ✅ NER model: {out_path} ({sz:.1f} MB)")
    return sz


if __name__ == "__main__":
    print("🧠 Ping2Task — Re-exporting ONNX Models (Legacy Exporter)\n")
    os.makedirs(OUTPUT_DIR, exist_ok=True)
    s1 = train_and_export_intent()
    s2 = train_and_export_ner()
    print(f"\n✅ Done! Intent: {s1:.1f} MB, NER: {s2:.1f} MB")
    print("   Rebuild the Android app in Android Studio.")
