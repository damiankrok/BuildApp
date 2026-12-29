package com.buildplan.preview.edit

import com.buildplan.preview.analyzer.local.NodeProcessService

/** The process of the house editor's engine (`android:process=":editor"`): it lives as long as somebody edits. */
class HouseEditorService : NodeProcessService()

/** The same engine at work on a drawing, in the `:sketch` process: the open house's goes on beside it. */
class SketchEngineService : NodeProcessService()
