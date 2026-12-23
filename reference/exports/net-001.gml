graph [
  directed 1
  node [
    id 0
    label "0"
    graphics [
      type  "ellipse"
      x 100
      y 100
      w 30.0
      h 30.0
      fill "#FF0000"
    ] 
  ]
  node [
    id 1
    label "1"
    graphics [
      type  "ellipse"
      x 175
      y 100
      w 30.0
      h 30.0
      fill "#FF0000"
    ] 
  ]
  node [
    id 2
    label "2"
    graphics [
      type  "ellipse"
      x 250
      y 100
      w 30.0
      h 30.0
      fill "#FF0000"
    ] 
  ]
  node [
    id 3
    label "3"
    graphics [
      x 100
      y 300
      w 30.0
      h 30.0
      type  "ellipse"
      fill "#00FF00"
    ] 
  ]
  node [
    id 4
    label "4"
    graphics [
      x 175
      y 300
      w 30.0
      h 30.0
      type  "ellipse"
      fill "#00FF00"
    ] 
  ]
  node [
    id 5
    label "5"
    graphics [
      x 250
      y 300
      w 30.0
      h 30.0
      type  "ellipse"
      fill "#00FF00"
    ] 
  ]
  node [
    id 6
    label "6"
    graphics [
      x 100
      y 200
      w 30.0
      h 30.0
      type  "ellipse"
      fill "#0000BB"
    ] 
  ]
  node [
    id 7
    label "7"
    graphics [
      x 175
      y 200
      w 30.0
      h 30.0
      type  "ellipse"
      fill "#0000BB"
    ] 
  ]
  edge [
    source 0
    target 3
    graphics [
      targetArrow "delta"
      width 4
      fill  "#00ff00"
    ] 
    LabelGraphics [
      text  "2.32"
    ] 
  ]
  edge [
    source 1
    target 3
    graphics [
      targetArrow "delta"
      width 4
      fill  "#0000ff"
    ] 
    LabelGraphics [
      text  "-1.15"
    ] 
  ]
  edge [
    source 2
    target 3
    graphics [
      targetArrow "delta"
      width 4
      fill  "#0000ff"
    ] 
    LabelGraphics [
      text  "-2.51"
    ] 
  ]
  edge [
    source 4
    target 3
    graphics [
      targetArrow "delta"
      width 4
      fill  "#0000ff"
    ] 
    LabelGraphics [
      text  "-3.57"
    ] 
  ]
  edge [
    source 4
    target 4
    graphics [
      targetArrow "delta"
      width 4
      fill  "#0000ff"
    ] 
    LabelGraphics [
      text  "-4.87"
    ] 
  ]
  edge [
    source 6
    target 4
    graphics [
      targetArrow "delta"
      width 4
      fill  "#0000ff"
    ] 
    LabelGraphics [
      text  "-1.93"
    ] 
  ]
  edge [
    source 3
    target 5
    graphics [
      targetArrow "delta"
      width 4
      fill  "#00ff00"
    ] 
    LabelGraphics [
      text  "2.53"
    ] 
  ]
  edge [
    source 7
    target 5
    graphics [
      targetArrow "delta"
      width 4
      fill  "#00ff00"
    ] 
    LabelGraphics [
      text  "3.04"
    ] 
  ]
  edge [
    source 0
    target 6
    graphics [
      targetArrow "delta"
      width 4
      fill  "#00ff00"
    ] 
    LabelGraphics [
      text  "2.19"
    ] 
  ]
  edge [
    source 2
    target 6
    graphics [
      targetArrow "delta"
      width 4
      fill  "#00ff00"
    ] 
    LabelGraphics [
      text  "2.83"
    ] 
  ]
  edge [
    source 7
    target 6
    graphics [
      targetArrow "delta"
      width 4
      fill  "#0000ff"
    ] 
    LabelGraphics [
      text  "-2.67"
    ] 
  ]
  edge [
    source 0
    target 7
    graphics [
      targetArrow "delta"
      width 4
      fill  "#0000ff"
    ] 
    LabelGraphics [
      text  "-3.40"
    ] 
  ]
  edge [
    source 5
    target 7
    graphics [
      targetArrow "delta"
      width 4
      fill  "#0000ff"
    ] 
    LabelGraphics [
      text  "-2.29"
    ] 
  ]
]
