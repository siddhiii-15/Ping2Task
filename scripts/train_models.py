"""
Ping2Task NLP Model Training Script — Enhanced Edition

Trains and exports ONNX models for the Ping2Task NLP engine:
1. Intent Classifier (TASK vs NON_TASK) — fine-tuned MiniLM-L6-v2
2. NER Model (ACTION, OBJECT, PERSON, TIME, DATE, EVENT) — fine-tuned DistilBERT

Enhanced with 200+ training examples covering:
- Task commands (imperative, requests, reminders)
- Questions (NOT tasks)
- Past-tense / completion statements (NOT tasks)
- Casual chat / noise (NOT tasks)
- Status updates (NOT tasks)
- Edge cases (ambiguous phrases)

Usage:
    pip install -r requirements.txt
    python train_models.py

Output:
    ../app/src/main/assets/models/intent_classifier.onnx
    ../app/src/main/assets/models/ner_model.onnx
"""

import os
import torch
import torch.nn as nn
from torch.utils.data import DataLoader, TensorDataset
from pathlib import Path

# Force legacy exporter (avoids issues with newer PyTorch)
os.environ["TORCH_ONNX_USE_NEW_EXPORTER"] = "0"

OUTPUT_DIR = Path("../app/src/main/assets/models")
MAX_SEQ_LENGTH = 128
BATCH_SIZE = 8
INTENT_EPOCHS = 15       # More epochs for better convergence
NER_EPOCHS = 20
LEARNING_RATE = 2e-5

# ════════════════════════════════════════════
#  INTENT TRAINING DATA  (200+ examples)
# ════════════════════════════════════════════

INTENT_TRAIN_DATA = [
    # ──────────────────────────────────────
    # TASK EXAMPLES (label = 1)
    # ──────────────────────────────────────

    # Imperative commands
    ("Remind me to submit the report by Friday", 1),
    ("Don't forget to buy groceries", 1),
    ("Call the dentist ASAP", 1),
    ("Please review the PR before EOD", 1),
    ("Submit the assignment by Monday", 1),
    ("Schedule a meeting with the team", 1),
    ("Book a flight for next week", 1),
    ("Pay the electricity bill today", 1),
    ("Fix the bug in the login page", 1),
    ("Send the invoice to the client", 1),
    ("Complete the presentation slides", 1),
    ("Update the project documentation", 1),
    ("Prepare the quarterly report", 1),
    ("Order supplies for the office", 1),
    ("Clean the garage this weekend", 1),
    ("Return the library books", 1),
    ("Confirm the restaurant reservation", 1),
    ("Upload the photos to the drive", 1),
    ("Visit the doctor tomorrow", 1),
    ("Deliver the package by 5 PM", 1),
    ("Cancel the subscription", 1),
    ("Attend the webinar at 2 PM", 1),
    ("Write the blog post draft", 1),
    ("Take out the trash tonight", 1),
    ("Drop off the dry cleaning", 1),
    ("Go to the bank before it closes", 1),
    ("Print the boarding passes", 1),
    ("Renew my gym membership", 1),
    ("Pick up the medicine from pharmacy", 1),
    ("Set up the new monitor", 1),
    ("Backup all my files today", 1),
    ("Talk to the professor after class", 1),
    ("Submit the tax documents this week", 1),
    ("Organize the closet this weekend", 1),
    ("Plan the birthday party", 1),
    ("Follow up with the recruiter", 1),
    ("Install the new software update", 1),
    ("Register for the conference", 1),
    ("Apply for the scholarship", 1),
    ("Repair the kitchen faucet", 1),
    ("Contact the landlord about the leak", 1),
    ("Bring snacks to the meeting", 1),

    # Requests / polite commands
    ("Can you pick up the kids at 3?", 1),
    ("Could you send the file to HR?", 1),
    ("Would you water the plants please?", 1),
    ("Will you finish the slides tonight?", 1),
    ("Can you book the venue for Saturday?", 1),
    ("Could you review my resume before Monday?", 1),

    # Need/have/must statements
    ("Need to finish the homework", 1),
    ("Have to call mom today", 1),
    ("Must renew my passport", 1),
    ("Should take the car for service", 1),
    ("I need to buy groceries before weekend", 1),
    ("We have to submit the project by Friday", 1),
    ("I must attend the training session", 1),

    # Remember / remind patterns
    ("Remember to water the plants", 1),
    ("Make sure to lock the doors", 1),
    ("Don't forget to charge the laptop", 1),
    ("Remind me about the meeting at 4", 1),
    ("Be sure to save the document", 1),

    # Events / meetings (future-facing)
    ("Meeting with Raj tomorrow at 10 AM", 1),
    ("Team standup at 9:30 AM tomorrow", 1),
    ("Client demo on Wednesday afternoon", 1),
    ("Interview with Jane at 3 PM", 1),
    ("Schedule sync with design team", 1),
    ("Conference call at 11 AM", 1),
    ("Product review meeting next Monday", 1),
    ("Dentist appointment on March 20", 1),

    # WhatsApp / messaging style tasks
    ("bro buy milk on the way home", 1),
    ("pls send me the notes before exam", 1),
    ("remind me to call electrician tmrw", 1),
    ("pick up my parcel from courier", 1),
    ("hey finish the assignment tonight", 1),
    ("dude pay the wifi bill its overdue", 1),
    ("grab some coffee on ur way", 1),
    ("dont forget to bring the charger tomorrow", 1),

    # ──────────────────────────────────────
    # NON-TASK: Questions (label = 0)
    # ──────────────────────────────────────
    ("is there a meet today at 5pm?", 0),
    ("is there a meeting tomorrow?", 0),
    ("do we have class today?", 0),
    ("what time is the meeting?", 0),
    ("when is the deadline?", 0),
    ("where is the conference room?", 0),
    ("who is attending the webinar?", 0),
    ("are there any updates?", 0),
    ("did you finish the report?", 0),
    ("has the package arrived?", 0),
    ("how is the project going?", 0),
    ("any news about the interview?", 0),
    ("will there be a meeting today?", 0),
    ("what's the status of the PR?", 0),
    ("is the assignment due today?", 0),
    ("do you know when the exam is?", 0),
    ("where did you put the keys?", 0),
    ("have you seen my phone?", 0),
    ("who called earlier?", 0),
    ("is the office open tomorrow?", 0),
    ("how long does the meeting last?", 0),
    ("what did the teacher say?", 0),
    ("when does the sale start?", 0),
    ("is it raining outside?", 0),
    ("can I join the call late?", 0),
    ("should I bring anything?", 0),

    # ──────────────────────────────────────
    # NON-TASK: Past-tense / completed (label = 0)
    # ──────────────────────────────────────
    ("meet is completed today and you have done good", 0),
    ("meeting is done for today", 0),
    ("I have completed the assignment", 0),
    ("the report was submitted yesterday", 0),
    ("task is finished", 0),
    ("already done with the homework", 0),
    ("just finished the presentation", 0),
    ("project was delivered on time", 0),
    ("the issue has been resolved", 0),
    ("successfully completed the training", 0),
    ("I already submitted the form", 0),
    ("the order has been placed", 0),
    ("we finished the sprint review", 0),
    ("payment was processed yesterday", 0),
    ("the bug fix is deployed", 0),
    ("I've already called the client", 0),
    ("the files have been uploaded", 0),
    ("meeting went well today", 0),
    ("assignment was graded already", 0),
    ("I returned the library books yesterday", 0),

    # ──────────────────────────────────────
    # NON-TASK: Casual chat / noise (label = 0)
    # ──────────────────────────────────────
    ("haha that's so funny 😂", 0),
    ("Good morning everyone!", 0),
    ("shared a photo", 0),
    ("ok sounds good 👍", 0),
    ("thanks for letting me know", 0),
    ("lol that's hilarious", 0),
    ("hey how are you?", 0),
    ("yeah I agree", 0),
    ("nice work!", 0),
    ("that's great news", 0),
    ("see you later", 0),
    ("no problem", 0),
    ("sure thing", 0),
    ("happy birthday!", 0),
    ("congratulations on the promotion", 0),
    ("I'm doing well", 0),
    ("what's up?", 0),
    ("hello there", 0),
    ("good night everyone", 0),
    ("sent a photo", 0),
    ("shared a video", 0),
    ("missed call from John", 0),
    ("voice message", 0),
    ("sticker", 0),
    ("is typing...", 0),
    ("wow that's amazing", 0),
    ("cool story bro", 0),
    ("oh I see", 0),
    ("alright then", 0),
    ("😊❤️👍", 0),
    ("lmao that's crazy", 0),
    ("yes I think so too", 0),
    ("nah not really", 0),
    ("that was fun", 0),
    ("looking forward to it", 0),
    ("thank you so much", 0),
    ("you're welcome", 0),
    ("have a nice day", 0),
    ("take care", 0),
    ("bye see you tomorrow", 0),
    ("great job on the project", 0),
    ("love this!", 0),
    ("omg really?", 0),
    ("I know right", 0),
    ("same here", 0),
    ("sleep well", 0),
    ("enjoy your weekend", 0),
    ("that makes sense", 0),
    ("interesting article", 0),
    ("sounds like a plan", 0),

    # ──────────────────────────────────────
    # NON-TASK: Status updates / info sharing (label = 0)
    # ──────────────────────────────────────
    ("the weather is nice today", 0),
    ("I'm stuck in traffic", 0),
    ("just reached home", 0),
    ("currently in a meeting", 0),
    ("I'll be late today", 0),
    ("the wifi is down", 0),
    ("battery is low", 0),
    ("I'm on my way", 0),
    ("the teacher didn't come today", 0),
    ("class got cancelled", 0),
    ("the store is closed", 0),
    ("food was good", 0),
    ("movie was amazing", 0),
    ("traffic is terrible right now", 0),
    ("the flight got delayed", 0),
    ("I'm feeling sick today", 0),
    ("India won the match!", 0),
    ("the server is down again", 0),

    # ──────────────────────────────────────
    # NON-TASK: Appreciation / reactions (label = 0)
    # ──────────────────────────────────────
    ("well done everyone", 0),
    ("great job on the presentation", 0),
    ("you did an awesome job", 0),
    ("proud of the team", 0),
    ("the demo was fantastic", 0),
    ("excellent work", 0),
    ("keep up the good work", 0),
    ("amazing effort by the team", 0),
    ("that was a great meeting", 0),
    ("you nailed it!", 0),
]


# ════════════════════════════════════════════
#  NER TRAINING DATA  (30+ examples)
# ════════════════════════════════════════════

NER_TRAIN_DATA = [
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
    # Additional NER examples
    ("email the professor about the extension",
     {"email": "ACTION", "professor": "PERSON", "extension": "OBJECT"}),
    ("clean the kitchen before mom arrives",
     {"clean": "ACTION", "kitchen": "OBJECT", "mom": "PERSON"}),
    ("remind priya about the party on saturday",
     {"remind": "ACTION", "priya": "PERSON", "party": "EVENT", "saturday": "DATE"}),
    ("buy tickets for the concert next friday",
     {"buy": "ACTION", "tickets": "OBJECT", "concert": "EVENT", "friday": "DATE"}),
    ("interview with google on monday at 11 am",
     {"interview": "EVENT", "google": "PERSON", "monday": "DATE", "11": "TIME"}),
    ("submit assignment to professor sharma by march 25",
     {"submit": "ACTION", "assignment": "OBJECT", "sharma": "PERSON", "march": "DATE", "25": "DATE"}),
    ("order pizza for dinner tonight",
     {"order": "ACTION", "pizza": "OBJECT", "tonight": "TIME"}),
    ("return the laptop to rahul tomorrow",
     {"return": "ACTION", "laptop": "OBJECT", "rahul": "PERSON", "tomorrow": "TIME"}),
    ("standup meeting at 9 am with the team",
     {"standup": "EVENT", "meeting": "EVENT", "9": "TIME"}),
    ("renew passport before june",
     {"renew": "ACTION", "passport": "OBJECT", "june": "DATE"}),
]


def train_intent_classifier():
    """Fine-tune MiniLM for intent classification using direct PyTorch loop."""
    from transformers import AutoTokenizer, AutoModelForSequenceClassification

    print("═══════════════════════════════════════")
    print("  Training Intent Classifier (MiniLM)")
    print(f"  Dataset: {len(INTENT_TRAIN_DATA)} examples")
    print(f"  Epochs: {INTENT_EPOCHS}, LR: {LEARNING_RATE}")
    print("═══════════════════════════════════════")

    task_count = sum(1 for _, l in INTENT_TRAIN_DATA if l == 1)
    non_task_count = sum(1 for _, l in INTENT_TRAIN_DATA if l == 0)
    print(f"  TASK examples: {task_count}")
    print(f"  NON_TASK examples: {non_task_count}\n")

    tokenizer = AutoTokenizer.from_pretrained(
        "sentence-transformers/all-MiniLM-L6-v2"
    )
    model = AutoModelForSequenceClassification.from_pretrained(
        "sentence-transformers/all-MiniLM-L6-v2",
        num_labels=2,
        ignore_mismatched_sizes=True
    )

    texts = [t for t, _ in INTENT_TRAIN_DATA]
    labels = [l for _, l in INTENT_TRAIN_DATA]

    encoded = tokenizer(
        texts,
        truncation=True,
        padding="max_length",
        max_length=MAX_SEQ_LENGTH,
        return_tensors="pt"
    )

    input_ids = encoded["input_ids"]
    attention_mask = encoded["attention_mask"]
    labels_tensor = torch.tensor(labels, dtype=torch.long)

    dataset = TensorDataset(input_ids, attention_mask, labels_tensor)
    loader = DataLoader(dataset, batch_size=BATCH_SIZE, shuffle=True)

    # Class weights to handle potential imbalance
    weight = torch.tensor([1.0, 1.0])  # balanced
    if task_count != non_task_count:
        weight = torch.tensor([task_count / len(INTENT_TRAIN_DATA),
                               non_task_count / len(INTENT_TRAIN_DATA)])
        weight = 1.0 / weight
        weight = weight / weight.sum() * 2  # normalize

    optimizer = torch.optim.AdamW(model.parameters(), lr=LEARNING_RATE)
    loss_fn = nn.CrossEntropyLoss(weight=weight)

    model.train()
    for epoch in range(INTENT_EPOCHS):
        total_loss = 0.0
        correct = 0
        total = 0

        for batch_ids, batch_mask, batch_labels in loader:
            optimizer.zero_grad()
            outputs = model(input_ids=batch_ids, attention_mask=batch_mask)
            logits = outputs.logits
            loss = loss_fn(logits, batch_labels)
            loss.backward()
            optimizer.step()

            total_loss += loss.item()
            preds = torch.argmax(logits, dim=1)
            correct += (preds == batch_labels).sum().item()
            total += batch_labels.size(0)

        acc = correct / total * 100
        avg_loss = total_loss / len(loader)
        print(f"  Epoch {epoch+1}/{INTENT_EPOCHS} — Loss: {avg_loss:.4f}, Accuracy: {acc:.1f}%")

    # Export to ONNX
    model.eval()
    print("\n  Exporting to ONNX...")

    dummy_ids = torch.ones(1, MAX_SEQ_LENGTH, dtype=torch.long)
    dummy_mask = torch.ones(1, MAX_SEQ_LENGTH, dtype=torch.long)

    output_path = OUTPUT_DIR / "intent_classifier.onnx"

    with torch.no_grad():
        torch.onnx.export(
            model,
            (dummy_ids, dummy_mask),
            str(output_path),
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

    size_mb = output_path.stat().st_size / 1024 / 1024
    print(f"  ✅ Saved: {output_path} ({size_mb:.1f} MB)")

    # Final evaluation
    model.eval()
    print("\n  Final Evaluation:")
    correct = 0
    total = 0
    false_positives = []
    false_negatives = []

    with torch.no_grad():
        for i, (text, label) in enumerate(INTENT_TRAIN_DATA):
            enc = tokenizer(text, truncation=True, padding="max_length",
                           max_length=MAX_SEQ_LENGTH, return_tensors="pt")
            out = model(input_ids=enc["input_ids"], attention_mask=enc["attention_mask"])
            pred = torch.argmax(out.logits, dim=1).item()
            if pred == label:
                correct += 1
            else:
                if pred == 1 and label == 0:
                    false_positives.append(text)
                elif pred == 0 and label == 1:
                    false_negatives.append(text)
            total += 1

    print(f"  Training Accuracy: {correct/total*100:.1f}%")
    if false_positives:
        print(f"  ⚠ False Positives ({len(false_positives)}):")
        for fp in false_positives[:5]:
            print(f"    → \"{fp}\"")
    if false_negatives:
        print(f"  ⚠ False Negatives ({len(false_negatives)}):")
        for fn in false_negatives[:5]:
            print(f"    → \"{fn}\"")


def train_ner_model():
    """Fine-tune DistilBERT for NER using direct PyTorch loop."""
    from transformers import AutoTokenizer, AutoModelForTokenClassification

    print("\n═══════════════════════════════════════")
    print("  Training NER Model (DistilBERT)")
    print(f"  Dataset: {len(NER_TRAIN_DATA)} examples")
    print(f"  Epochs: {NER_EPOCHS}, LR: {LEARNING_RATE}")
    print("═══════════════════════════════════════")

    label_list = ["O", "ACTION", "OBJECT", "PERSON", "TIME", "DATE", "EVENT"]
    label_to_id = {l: i for i, l in enumerate(label_list)}

    tokenizer = AutoTokenizer.from_pretrained("distilbert-base-uncased")
    model = AutoModelForTokenClassification.from_pretrained(
        "distilbert-base-uncased",
        num_labels=len(label_list),
        ignore_mismatched_sizes=True
    )

    all_input_ids = []
    all_attention_masks = []
    all_labels = []

    for text, entity_map in NER_TRAIN_DATA:
        encoded = tokenizer(
            text,
            truncation=True,
            padding="max_length",
            max_length=MAX_SEQ_LENGTH,
            return_tensors="pt"
        )
        words = text.lower().split()
        labels = [label_to_id["O"]] * MAX_SEQ_LENGTH

        token_idx = 1  # skip [CLS]
        for word in words:
            word_tokens = tokenizer.tokenize(word)
            word_lower = word.lower()
            label = entity_map.get(word_lower, "O")
            for _ in word_tokens:
                if token_idx < MAX_SEQ_LENGTH - 1:
                    labels[token_idx] = label_to_id[label]
                    token_idx += 1

        all_input_ids.append(encoded["input_ids"].squeeze(0))
        all_attention_masks.append(encoded["attention_mask"].squeeze(0))
        all_labels.append(torch.tensor(labels, dtype=torch.long))

    input_ids = torch.stack(all_input_ids)
    attention_mask = torch.stack(all_attention_masks)
    labels_tensor = torch.stack(all_labels)

    dataset = TensorDataset(input_ids, attention_mask, labels_tensor)
    loader = DataLoader(dataset, batch_size=BATCH_SIZE, shuffle=True)

    optimizer = torch.optim.AdamW(model.parameters(), lr=LEARNING_RATE)
    loss_fn = nn.CrossEntropyLoss(ignore_index=-100)

    model.train()
    for epoch in range(NER_EPOCHS):
        total_loss = 0.0

        for batch_ids, batch_mask, batch_labels in loader:
            optimizer.zero_grad()
            outputs = model(input_ids=batch_ids, attention_mask=batch_mask)
            logits = outputs.logits

            logits_flat = logits.view(-1, len(label_list))
            labels_flat = batch_labels.view(-1)
            loss = loss_fn(logits_flat, labels_flat)
            loss.backward()
            optimizer.step()

            total_loss += loss.item()

        avg_loss = total_loss / len(loader)
        print(f"  Epoch {epoch+1}/{NER_EPOCHS} — Loss: {avg_loss:.4f}")

    # Export to ONNX
    model.eval()
    print("\n  Exporting to ONNX...")

    dummy_ids = torch.ones(1, MAX_SEQ_LENGTH, dtype=torch.long)
    dummy_mask = torch.ones(1, MAX_SEQ_LENGTH, dtype=torch.long)

    output_path = OUTPUT_DIR / "ner_model.onnx"

    with torch.no_grad():
        torch.onnx.export(
            model,
            (dummy_ids, dummy_mask),
            str(output_path),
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

    size_mb = output_path.stat().st_size / 1024 / 1024
    print(f"  ✅ Saved: {output_path} ({size_mb:.1f} MB)")


def main():
    print("🧠 Ping2Task Model Training — Enhanced Edition")
    print("═══════════════════════════════════════\n")

    OUTPUT_DIR.mkdir(parents=True, exist_ok=True)

    train_intent_classifier()
    train_ner_model()

    intent_path = OUTPUT_DIR / "intent_classifier.onnx"
    ner_path = OUTPUT_DIR / "ner_model.onnx"

    print("\n═══════════════════════════════════════")
    print("  ✅ All models trained and exported!")
    print("═══════════════════════════════════════")
    print(f"\n  Intent classifier: {intent_path.stat().st_size / 1024 / 1024:.1f} MB")
    print(f"  NER model:         {ner_path.stat().st_size / 1024 / 1024:.1f} MB")
    print(f"\n  Models are in: {OUTPUT_DIR.resolve()}")
    print("\n  Rebuild the Android app in Android Studio.")


if __name__ == "__main__":
    main()
