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
      x 100
      y 200
      w 30.0
      h 30.0
      type  "ellipse"
      fill "#0000BB"
    ] 
  ]
  edge [
    source 1
    target 4
    graphics [
      targetArrow "delta"
      width 4
      fill  "#0000ff"
    ] 
    LabelGraphics [
      fontSize  12
      fontName  "Dialog"
      model "six_pos"
      position  "tail"
    ]
  ]
  edge [
    source 3
    target 4
    graphics [
      targetArrow "delta"
      width 4
      fill  "#0000ff"
    ] 
    LabelGraphics [
      fontSize  12
      fontName  "Dialog"
      model "six_pos"
      position  "tail"
    ]
  ]
]
