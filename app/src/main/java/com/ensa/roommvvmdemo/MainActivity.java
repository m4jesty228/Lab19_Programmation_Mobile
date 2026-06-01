package com.ensa.roommvvmdemo;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.ensa.roommvvmdemo.R;
import com.ensa.roommvvmdemo.data.local.Note;
import com.ensa.roommvvmdemo.ui.NoteAdapter;
import com.ensa.roommvvmdemo.viewmodel.NoteViewModel;

public class MainActivity extends AppCompatActivity {

    private NoteViewModel noteViewModel;
    private EditText etTitle, etDescription;
    private NoteAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        etTitle = findViewById(R.id.etTitle);
        etDescription = findViewById(R.id.etDescription);
        Button btnAdd = findViewById(R.id.btnAdd);
        Button btnDeleteAll = findViewById(R.id.btnDeleteAll);

        RecyclerView recyclerView = findViewById(R.id.recyclerView);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setHasFixedSize(true);

        adapter = new NoteAdapter();
        recyclerView.setAdapter(adapter);

        noteViewModel = new ViewModelProvider(this).get(NoteViewModel.class);
        noteViewModel.getAllNotes().observe(this, adapter::setNotes);

        btnAdd.setOnClickListener(v -> saveNote());

        btnDeleteAll.setOnClickListener(v -> confirmDeleteAll());

        adapter.setOnItemLongClickListener(note -> {
            noteViewModel.delete(note);
            Toast.makeText(this, "Note supprimée", Toast.LENGTH_SHORT).show();
        });

        adapter.setOnItemClickListener(note ->
                Toast.makeText(this, "📝 " + note.getTitle(), Toast.LENGTH_SHORT).show()
        );
    }

    private void saveNote() {
        String title = etTitle.getText().toString().trim();
        String description = etDescription.getText().toString().trim();

        if (title.isEmpty() || description.isEmpty()) {
            Toast.makeText(this, "⚠️ Remplis le titre et la description", Toast.LENGTH_SHORT).show();
            return;
        }

        noteViewModel.insert(new Note(title, description));
        etTitle.setText("");
        etDescription.setText("");
        Toast.makeText(this, "✅ Note ajoutée", Toast.LENGTH_SHORT).show();
    }

    private void confirmDeleteAll() {
        new AlertDialog.Builder(this)
                .setTitle("Supprimer tout")
                .setMessage("Confirmer la suppression de toutes les notes ?")
                .setPositiveButton("Supprimer", (d, w) -> {
                    noteViewModel.deleteAllNotes();
                    Toast.makeText(this, "🗑️ Toutes les notes supprimées", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Annuler", null)
                .show();
    }
}