declare module '@penpot/plugin-types' {
  interface PenpotExperiments {
    /**
     * Notes in plugins: the notes on the layers of the current page.
     */
    notesInPlugins: NotesInPluginsContext;
  }

  interface ShapeExperiments {
    /**
     * Notes in plugins: the layer's note.
     */
    notesInPlugins: NotesInPluginsShape;
  }

  interface NotesInPluginsNote {
    /** The id of the layer with the note. */
    readonly shapeId: string;
    /** The name of the layer. */
    readonly name: string;
    /** The note. */
    readonly note: string;
  }

  interface NotesInPluginsContext {
    /**
     * Lists the layers of the current page that have a note, sorted by
     * name. Needs `content:read`.
     */
    list(): NotesInPluginsNote[];
  }

  interface NotesInPluginsShape {
    /**
     * The layer's note, undefined without one. Setting it needs
     * `content:write`; a blank note removes it. At most 2000 characters.
     */
    note: string | undefined;
  }
}
